const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const CHARLIE_UID = "charlie_uid_003";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("synced_documents").get()
  );
  await assertFails(unauthDb.collection("shared_folders").get());
  await assertFails(unauthDb.collection("share_links").get());
});

test("Synced documents: owner create, partial update, query, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  const validPayload = {
    userId: ALICE_UID,
    localDocId: 12,
    title: "Q4 Tax Receipt",
    pageCount: 3,
    folderName: "Finance",
    tags: ["tax", "receipt"],
    ocrPreview: "Total USD 184.50",
    totalSizeBytes: 245000,
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("synced_documents")
      .doc("doc_12")
      .set(validPayload)
  );

  // Partial update succeeds without changing createdAt/userId
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("synced_documents")
      .doc("doc_12")
      .update({
        title: "Q4 Tax Receipt Final",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // List query under user subcollection succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("synced_documents").get()
  );

  // Ghost field & future timestamp rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("synced_documents")
      .doc("doc_bad")
      .set({ ...validPayload, isAdmin: true })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("synced_documents")
      .doc("doc_future")
      .set({ ...validPayload, createdAt: new Date(Date.now() + 60000) })
  );

  // Cross-user isolation enforced
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("synced_documents").doc("doc_12").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("synced_documents").get()
  );
});

test("Shared folders and entries: collaborator access, permissions, and query alignment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("shared_folders").doc("folder_1").set({
      ownerId: ALICE_UID,
      name: "Legal Contracts",
      memberUids: [ALICE_UID, BOB_UID],
      memberEmails: ["alice@example.com", "bob@example.com"],
      permission: "comment",
      documentCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered memberUids query succeeds for Alice and Bob; unfiltered fails
  await assertSucceeds(
    bobDb.collection("shared_folders").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("shared_folders").get());
  await assertFails(charlieDb.collection("shared_folders").doc("folder_1").get());

  // Bob (comment permission) can add an entry with matching memberUids
  await assertSucceeds(
    bobDb
      .collection("shared_folders")
      .doc("folder_1")
      .collection("entries")
      .doc("entry_1")
      .set({
        folderId: "folder_1",
        authorId: BOB_UID,
        authorName: "Bob",
        memberUids: [ALICE_UID, BOB_UID],
        title: "NDA Draft v2",
        commentText: "Reviewed clause 4 and approved.",
        pageCount: 2,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Bob can query entries he is a member of
  await assertSucceeds(
    bobDb
      .collection("shared_folders")
      .doc("folder_1")
      .collection("entries")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Charlie cannot read entry_1 directly, query unfiltered, or query Alice's entries
  await assertFails(
    charlieDb
      .collection("shared_folders")
      .doc("folder_1")
      .collection("entries")
      .doc("entry_1")
      .get()
  );
  await assertFails(
    charlieDb
      .collection("shared_folders")
      .doc("folder_1")
      .collection("entries")
      .get()
  );
  await assertFails(
    charlieDb
      .collection("shared_folders")
      .doc("folder_1")
      .collection("entries")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );
});

test("Share links: owner CRUD and filtered query alignment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const hash64 = "a".repeat(64);

  await assertSucceeds(
    aliceDb.collection("share_links").doc("link_1").set({
      ownerId: ALICE_UID,
      documentTitle: "Passport Copy",
      summaryText: "Verified scan",
      passcodeHash: hash64,
      expiresAtEpochMs: Date.now() + 86400000,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("share_links").where("ownerId", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("share_links").get());
  await assertFails(bobDb.collection("share_links").doc("link_1").delete());
});
