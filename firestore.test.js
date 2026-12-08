const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_trader_01";
const BOB_UID = "bob_trader_02";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validTradePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    tradeCode: "GE-0001",
    instrument: "XAUUSD",
    strategyId: "strat_orb",
    strategyName: "London Open Breakout",
    setupName: "BOS Retest",
    direction: "BUY",
    status: "WIN",
    entryEpochMillis: 1733554800000,
    exitEpochMillis: 1733560200000,
    entryDateIst: "2024-12-07",
    entryTimeIst: "12:30:00",
    exitDateIst: "2024-12-07",
    exitTimeIst: "14:00:00",
    holdingDurationSeconds: 5400,
    overnightTrade: false,
    entryPrice: 2635.5,
    exitPrice: 2648.0,
    stopLoss: 2630.0,
    takeProfit: 2648.0,
    riskAmount: 100.0,
    riskPercent: 1.0,
    rewardAmount: 227.27,
    actualPnl: 227.27,
    rMultiple: 2.27,
    plannedRR: 2.27,
    realizedRR: 2.27,
    sessionName: "LONDON",
    entryReason: "Clean displacement and FVG fill",
    exitReason: "TP hit at previous high",
    notes: "Followed checklist strictly",
    ruleFollowed: true,
    tags: ["london", "fvg"],
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validStrategyPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    name: "London Open Breakout",
    description: "Gold breakout after Asian range sweep",
    setupRules: "1. Sweep Asia high/low\n2. M5 BOS\n3. Limit on FVG",
    riskParameters: "Max 1% risk per trade, min 2R target",
    defaultRiskPercent: 1.0,
    defaultPlannedRR: 2.0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validSettingsPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    initialBalance: 10000.0,
    defaultInstrument: "XAUUSD",
    defaultCurrency: "USD",
    timezone: "Asia/Kolkata",
    defaultRiskPercent: 1.0,
    contractMultiplier: 1.0,
    asiaStartMinute: 210,
    asiaEndMinute: 750,
    londonStartMinute: 750,
    londonEndMinute: 1110,
    newYorkStartMinute: 1050,
    newYorkEndMinute: 180,
    customSessionName: "London-NY Overlap",
    customStartMinute: 1050,
    customEndMinute: 1290,
    timeBucketMode: "HOURLY",
    customIntervalMinutes: 60,
    breakevenMode: "IGNORE",
    winRateDenominatorMode: "ALL_TRADES",
    darkThemeEnabled: true,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write trades, strategies, or settings", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection(`users/${ALICE_UID}/trades`).get());
  await assertFails(unauth.doc(`users/${ALICE_UID}/trades/trade_1`).set(validTradePayload(ALICE_UID)));
  await assertFails(unauth.doc(`users/${ALICE_UID}/strategies/strat_1`).set(validStrategyPayload(ALICE_UID)));
  await assertFails(unauth.doc(`users/${ALICE_UID}/settings/preferences`).set(validSettingsPayload(ALICE_UID)));
});

test("Owner can create, list, partially update, and delete trades; invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const tradeRef = aliceDb.doc(`users/${ALICE_UID}/trades/trade_1`);

  await assertSucceeds(tradeRef.set(validTradePayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/trades`).get());

  // Partial update preserving createdAt and userId
  await assertSucceeds(
    tradeRef.update({
      actualPnl: 250.0,
      rMultiple: 2.5,
      notes: "Updated review note",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    tradeRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field / @DocumentId id injection
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/trades/trade_2`).set(validTradePayload(ALICE_UID, { id: "trade_2" }))
  );

  // Reject exitEpochMillis < entryEpochMillis
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/trades/trade_3`).set(
      validTradePayload(ALICE_UID, { entryEpochMillis: 2000, exitEpochMillis: 1000 })
    )
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/trades/trade_4`).set(
      validTradePayload(ALICE_UID, { createdAt: new Date(Date.now() + 120000) })
    )
  );

  await assertSucceeds(tradeRef.delete());
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`users/${ALICE_UID}/trades/trade_1`).set(validTradePayload(ALICE_UID));
    await ctx.firestore().doc(`users/${ALICE_UID}/strategies/strat_1`).set(validStrategyPayload(ALICE_UID));
    await ctx.firestore().doc(`users/${ALICE_UID}/settings/preferences`).set(validSettingsPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.doc(`users/${ALICE_UID}/trades/trade_1`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/trades`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/trades/trade_1`).update({ notes: "Hijacked" }));
  await assertFails(bobDb.doc(`users/${ALICE_UID}/trades/trade_1`).delete());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/strategies/strat_1`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/settings/preferences`).get());
});

test("Owner can CRUD strategies and settings with schema validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  const stratRef = aliceDb.doc(`users/${ALICE_UID}/strategies/strat_1`);
  await assertSucceeds(stratRef.set(validStrategyPayload(ALICE_UID)));
  await assertSucceeds(stratRef.update({ name: "NY Sweep", updatedAt: new Date(Date.now() - 1000) }));
  await assertSucceeds(stratRef.delete());

  const settingsRef = aliceDb.doc(`users/${ALICE_UID}/settings/preferences`);
  await assertSucceeds(settingsRef.set(validSettingsPayload(ALICE_UID)));
  await assertSucceeds(
    settingsRef.update({ initialBalance: 25000.0, breakevenMode: "BREAK_STREAK", updatedAt: new Date(Date.now() - 1000) })
  );

  // Reject non-IST timezone
  await assertFails(
    settingsRef.update({ timezone: "America/New_York", updatedAt: new Date(Date.now() - 1000) })
  );
});
