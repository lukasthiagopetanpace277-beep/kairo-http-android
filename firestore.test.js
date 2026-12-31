const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validProfile(uid, overrides = {}) {
  const now = new Date(Date.now() - 10000);
  return {
    userId: uid,
    displayName: "Alice Kairo",
    email: "alice@example.com",
    role: "user",
    createdAt: now,
    updatedAt: now,
    lastLoginAt: now,
    ...overrides,
  };
}

test("Unauthenticated user cannot read or write profiles or audit logs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("audit_logs").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("audit_logs").doc("log_1").set({
      userId: ALICE_UID,
      action: "SIGN_IN",
      detail: "Unauthorized",
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, read, partially update, and delete own profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(ref.set(validProfile(ALICE_UID, { bridgeTokenEnc: "gcm1:abc:def" })));
  await assertSucceeds(ref.get());
  await assertSucceeds(aliceDb.collection("users").where("userId", "==", ALICE_UID).get());

  // Action 1: displayName update
  await assertSucceeds(
    ref.update({
      displayName: "Alice Updated",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 2: sign-in refresh
  await assertSucceeds(
    ref.update({
      lastLoginAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Action 3: rotate encrypted bridge token envelope
  await assertSucceeds(
    ref.update({
      bridgeTokenEnc: "gcm1:xyz:999",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Delete own profile
  await assertSucceeds(ref.delete());
});

test("Shadow fields, role elevation, future timestamps, and immutable mutations are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID);

  // Cannot self-assign admin role on create
  await assertFails(ref.set(validProfile(ALICE_UID, { role: "admin" })));

  // Cannot pass @DocumentId "id" key or ghost field
  await assertFails(ref.set(validProfile(ALICE_UID, { id: ALICE_UID })));
  await assertFails(ref.set(validProfile(ALICE_UID, { isVerified: true })));

  // Cannot pass future timestamp
  await assertFails(ref.set(validProfile(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })));

  await assertSucceeds(ref.set(validProfile(ALICE_UID)));

  // Cannot mutate role or createdAt or userId
  await assertFails(ref.update({ role: "admin", updatedAt: new Date(Date.now() - 500) }));
  await assertFails(ref.update({ createdAt: new Date(Date.now() - 500), updatedAt: new Date(Date.now() - 500) }));
  await assertFails(ref.update({ userId: BOB_UID, updatedAt: new Date(Date.now() - 500) }));

  // Cannot submit empty or oversized displayName
  await assertFails(ref.update({ displayName: "", updatedAt: new Date(Date.now() - 500) }));
  await assertFails(ref.update({ displayName: "A".repeat(101), updatedAt: new Date(Date.now() - 500) }));
});

test("Cross-user isolation blocks reading, listing, and modifying another user's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set(validProfile(BOB_UID, { email: "bob@example.com" }));
    await db.collection("users").doc(BOB_UID).collection("audit_logs").doc("bob_log_1").set({
      userId: BOB_UID,
      action: "ACCOUNT_CREATED",
      detail: "Conta criada",
      createdAt: new Date(Date.now() - 5000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).update({ displayName: "Hacked", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("audit_logs").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("audit_logs").doc("bob_log_1").delete());
});

test("Audit logs allow owner create/list/get/delete, reject updates and invalid actions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const logsRef = aliceDb.collection("users").doc(ALICE_UID).collection("audit_logs");

  // Empty subcollection list works for owner
  await assertSucceeds(logsRef.get());

  // Valid create
  await assertSucceeds(
    logsRef.doc("log_1").set({
      userId: ALICE_UID,
      action: "ACCOUNT_CREATED",
      detail: "Conta criada com Google",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(logsRef.doc("log_1").get());
  await assertSucceeds(logsRef.orderBy("createdAt", "desc").limit(20).get());

  // Invalid action rejected
  await assertFails(
    logsRef.doc("log_bad").set({
      userId: ALICE_UID,
      action: "ADMIN_BYPASS",
      detail: "Bad action",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Updates strictly forbidden (immutable audit trail)
  await assertFails(logsRef.doc("log_1").update({ detail: "Tampered" }));

  // Owner can delete own log
  await assertSucceeds(logsRef.doc("log_1").delete());
});
