const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

test("Unauthenticated user: denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("documents").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("folders").get());
  await assertFails(unauthDb.collection("shared_links").doc("token_123").get());
});

test("UserProfile: owner create/update succeeds, cross-user and shadow fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Scan",
      email: "alice@example.com",
      planTier: "FREE",
      storageUsedBytes: 0,
      storageLimitBytes: 524288000,
      scanCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      scanCount: 3,
      storageUsedBytes: 204800,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user get/update denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));

  // Ghost field & invalid planTier rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      planTier: "ENTERPRISE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Folders and Documents: Kotlin-aligned payloads succeed, cross-user & @DocumentId id field fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("folder_work").set({
      userId: ALICE_UID,
      name: "Receipts & Taxes",
      colorHex: "#06B6D4",
      iconName: "receipt",
      documentCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").set({
      userId: ALICE_UID,
      title: "Invoice Q4",
      folderId: "folder_work",
      docType: "SCAN",
      pageCount: 2,
      fileSizeBytes: 184320,
      ocrText: "Total Due: $1,250.00",
      detectedLanguage: "English",
      tags: ["tax", "invoice"],
      favorite: true,
      trashed: false,
      offlineCached: true,
      thumbnailBase64: "",
      localPdfPath: "/data/user/0/app/files/doc_1.pdf",
      localPagePaths: ["/data/user/0/app/files/p1.jpg"],
      shareEnabled: false,
      sharePermission: "PRIVATE",
      shareToken: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // List subcollection succeeds for owner, fails for Bob
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("documents").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("documents").get());

  // Partial update preserving createdAt succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").update({
      title: "Invoice Q4 Audited",
      favorite: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject writing @DocumentId 'id' inside document body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_2").set({
      id: "doc_2",
      userId: ALICE_UID,
      title: "Invalid ID Field",
      folderId: "",
      docType: "SCAN",
      pageCount: 1,
      fileSizeBytes: 100,
      ocrText: "",
      detectedLanguage: "English",
      tags: [],
      favorite: false,
      trashed: false,
      offlineCached: true,
      thumbnailBase64: "",
      localPdfPath: "",
      localPagePaths: [],
      shareEnabled: false,
      sharePermission: "PRIVATE",
      shareToken: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("History, AI Sessions, and Shared Links enforce strict ownership and active permissions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("documents")
      .doc("doc_1")
      .collection("history")
      .doc("evt_1")
      .set({
        userId: ALICE_UID,
        action: "OCR Extracted",
        details: "Extracted 320 words in English",
        createdAt: ts,
      })
  );

  // History is append-only
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("documents")
      .doc("doc_1")
      .collection("history")
      .doc("evt_1")
      .update({ action: "Tampered" })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("ai_sessions").doc("sess_1").set({
      userId: ALICE_UID,
      documentId: "doc_1",
      documentTitle: "Invoice Q4",
      taskType: "SUMMARIZE",
      prompt: "Summarize key dates and amounts",
      response: "Total due is $1,250.00.",
      createdAt: ts,
    })
  );

  // Shared link create + get by token + filtered owner list
  await assertSucceeds(
    aliceDb.collection("shared_links").doc("share_tok_abc123").set({
      ownerId: ALICE_UID,
      documentId: "doc_1",
      title: "Invoice Q4",
      ocrText: "Total Due: $1,250.00",
      permission: "VIEW",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can get active share link by exact token, cannot list all shared links, cannot mutate Alice's link
  await assertSucceeds(bobDb.collection("shared_links").doc("share_tok_abc123").get());
  await assertFails(bobDb.collection("shared_links").get());
  await assertFails(
    bobDb.collection("shared_links").doc("share_tok_abc123").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice can list her own shared links with ownerId filter
  await assertSucceeds(
    aliceDb.collection("shared_links").where("ownerId", "==", ALICE_UID).get()
  );
});
