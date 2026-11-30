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
const DATABASE_ID = "ai-studio-android-aether-549b57b2-d862-412a-ac5b-811c9b3e28a9";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTimestamp() {
  return new Date(Date.now() - 2000);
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write memories or vaultItems", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("vaultItems").get()
  );
});

test("Owner can create, list, and update own encrypted memory", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const memRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("memories")
    .doc("mem_1");
  const ts = pastTimestamp();

  await assertSucceeds(
    memRef.set({
      userId: ALICE_UID,
      category: "preference",
      encryptedPayload: "base64ciphertext==",
      iv: "base64iv1234",
      searchTokens: ["coffee", "morning"],
      sourceDevice: "Pixel 9 Pro",
      importance: 4,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );

  await assertSucceeds(
    memRef.update({
      encryptedPayload: "updatedCipher==",
      updatedAt: pastTimestamp(),
    })
  );
});

test("Cross-user access to another user's vaultItems or memories fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastTimestamp();
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vaultItems")
      .doc("item_1")
      .set({
        userId: ALICE_UID,
        itemType: "keep_note",
        titlePreview: "Encrypted Note",
        encryptedPayload: "cipher==",
        iv: "iv12345678",
        searchTokens: ["groceries"],
        workspaceSynced: true,
        sourceDevice: "Pixel 9",
        createdAt: ts,
        updatedAt: ts,
      })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("vaultItems").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("vaultItems")
      .doc("item_1")
      .get()
  );
});

test("Shadow update with ghost field is rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const memRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("memories")
    .doc("mem_shadow");
  const ts = pastTimestamp();

  await assertFails(
    memRef.set({
      userId: ALICE_UID,
      category: "fact",
      encryptedPayload: "cipher==",
      iv: "iv12345678",
      sourceDevice: "Pixel",
      importance: 3,
      isAdmin: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Identity spoofing in payload is rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastTimestamp();
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("devices")
      .doc("dev_1")
      .set({
        userId: BOB_UID,
        deviceName: "Spoofed",
        platform: "android",
        appVersion: "1.0",
        e2eeReady: true,
        lastSyncAt: ts,
        createdAt: ts,
        updatedAt: ts,
      })
  );
});
