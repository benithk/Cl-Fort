const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_vault_123";
const BOB_UID = "bob_vault_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validConfig(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    saltBase64: "dGhpcyBpcyBhIHZhbGlkIHNhbHQgMTY=",
    verifierCiphertext: "ZW5jcnlwdGVkX3ZlcmlmaWVyX3Rva2VuX2Jhc2U2NA==",
    verifierIv: "MTIzNDU2Nzg5MDEyMzQ1Ng==",
    iterations: 120000,
    version: 1,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validEntry(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    title: "GitHub",
    username: "alice@example.com",
    websiteUrl: "https://github.com",
    category: "WORK",
    encryptedPassword: "ZW5jcnlwdGVkX3Bhc3N3b3JkX2Flc19nY20=",
    passwordIv: "YWJjZGVmZ2hpamtsbW5vcA==",
    favorite: true,
    strengthScore: 92,
    passwordHashTag: "a1b2c3d4e5f60718293a4b5c6d7e8f90",
    createdAt: ts,
    updatedAt: ts,
    passwordUpdatedAt: ts,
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("vault").doc("config").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("vault").doc("config").set(validConfig(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("entries").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("entries").doc("e1").set(validEntry(ALICE_UID))
  );
});

test("Vault config: owner create, get, update, delete succeed; other docIds and list denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const configRef = aliceDb.collection("users").doc(ALICE_UID).collection("vault").doc("config");

  await assertSucceeds(configRef.set(validConfig(ALICE_UID)));
  await assertSucceeds(configRef.get());
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("vault").get());
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("vault").doc("other").set(validConfig(ALICE_UID))
  );

  // Rotate master password config
  await assertSucceeds(
    configRef.update({
      saltBase64: "bmV3X3JhbmRvbV9zYWx0XzE2X2J5dGVz",
      verifierCiphertext: "bmV3X2VuY3J5cHRlZF92ZXJpZmllcl90b2tlbg==",
      verifierIv: "bmV3X2djbV9pdl8xMl9ieXRlcw==",
      iterations: 150000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Tampered future timestamp rejected
  await assertFails(
    configRef.update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(configRef.delete());
});

test("Vault entries: owner CRUD, partial updates, empty list, and notes deletion succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const entriesCol = aliceDb.collection("users").doc(ALICE_UID).collection("entries");

  // Empty list query must succeed (no existing() in allow list)
  await assertSucceeds(entriesCol.get());

  const entryRef = entriesCol.doc("entry_1");
  await assertSucceeds(entryRef.set(validEntry(ALICE_UID)));
  await assertSucceeds(entryRef.get());
  await assertSucceeds(entriesCol.get());

  // Toggle favorite partial update
  await assertSucceeds(
    entryRef.update({
      favorite: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Edit entry including encrypted notes
  await assertSucceeds(
    entryRef.update({
      title: "GitHub Pro",
      encryptedNotes: "ZW5jcnlwdGVkX25vdGVzX2hlcmU=",
      notesIv: "bm90ZXNfaXZfMTJfYnl0ZXM=",
      strengthScore: 95,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(entryRef.delete());
});

test("Vault entries: reject ghost fields, @DocumentId 'id', bad category, immutable createdAt change, cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const entryRef = aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_2");

  // Ghost field rejected
  await assertFails(
    entryRef.set({ ...validEntry(ALICE_UID), isAdmin: true })
  );

  // @DocumentId `id` field rejected
  await assertFails(
    entryRef.set({ ...validEntry(ALICE_UID), id: "entry_2" })
  );

  // Invalid category rejected
  await assertFails(
    entryRef.set({ ...validEntry(ALICE_UID), category: "UNKNOWN_CAT" })
  );

  // Spoofed userId rejected
  await assertFails(
    entryRef.set({ ...validEntry(BOB_UID) })
  );

  // Score out of bounds rejected
  await assertFails(
    entryRef.set({ ...validEntry(ALICE_UID), strengthScore: 150 })
  );

  // Create valid entry for cross-user & immutability tests
  await assertSucceeds(entryRef.set(validEntry(ALICE_UID)));

  // Immutable createdAt mutation rejected
  await assertFails(
    entryRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write/delete rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_2").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("entries").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_2").update({ title: "Hijack" })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_2").delete());
});
