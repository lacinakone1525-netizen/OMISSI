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

test("Unauthenticated user cannot read or write cloud_items", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/cloud_items`).get());
  await assertFails(
    unauthDb
      .collection(`users/${ALICE_UID}/cloud_items`)
      .doc("item_1")
      .set({
        userId: ALICE_UID,
        title: "Unauthorized note",
        itemType: "NOTE",
        textContent: "Blocked",
        mimeType: "text/plain",
        byteSize: 7,
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create note, create attachment, list, partial update, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Matches CloudVaultRepository create payload without contentBase64 or @DocumentId `id`
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/cloud_items`)
      .doc("note_1")
      .set({
        userId: ALICE_UID,
        title: "Code Wi-Fi",
        itemType: "NOTE",
        textContent: "Mon mot de passe cloud",
        mimeType: "text/plain",
        byteSize: 22,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Matches CloudVaultRepository create payload with optional contentBase64
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/cloud_items`)
      .doc("photo_1")
      .set({
        userId: ALICE_UID,
        title: "photo.jpg",
        itemType: "IMAGE",
        textContent: "",
        mimeType: "image/jpeg",
        contentBase64: "AAAA",
        byteSize: 3,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Matches CloudVaultRepository.observeCloudItems() query
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/cloud_items`)
      .orderBy("updatedAt", "desc")
      .get()
  );

  // Matches CloudVaultRepository.updateCloudNote() partial update
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/cloud_items`)
      .doc("note_1")
      .update({
        title: "Code Wi-Fi Maison",
        textContent: "Nouveau mot de passe",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/cloud_items`).doc("photo_1").delete()
  );
});

test("Rejects cross-user access, extra fields, immutable mutations, and bad payloads", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection(`users/${BOB_UID}/cloud_items`)
      .doc("bob_item")
      .set({
        userId: BOB_UID,
        title: "Secret Bob",
        itemType: "NOTE",
        textContent: "Privé",
        mimeType: "text/plain",
        byteSize: 5,
        createdAt: new Date(Date.now() - 10000),
        updatedAt: new Date(Date.now() - 10000),
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Cross-user read/list/write/delete denied
  await assertFails(aliceDb.collection(`users/${BOB_UID}/cloud_items`).get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/cloud_items`).doc("bob_item").get());
  await assertFails(
    aliceDb
      .collection(`users/${BOB_UID}/cloud_items`)
      .doc("bob_item")
      .update({ title: "Hijack", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(aliceDb.collection(`users/${BOB_UID}/cloud_items`).doc("bob_item").delete());

  // Ghost field & explicit @DocumentId `id` key rejected
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/cloud_items`)
      .doc("bad_ghost")
      .set({
        id: "bad_ghost",
        userId: ALICE_UID,
        title: "Bad",
        itemType: "NOTE",
        textContent: "",
        mimeType: "text/plain",
        byteSize: 0,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/cloud_items`)
      .doc("bad_future")
      .set({
        userId: ALICE_UID,
        title: "Future",
        itemType: "NOTE",
        textContent: "",
        mimeType: "text/plain",
        byteSize: 0,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Immutable createdAt mutation on update rejected
  await aliceDb
    .collection(`users/${ALICE_UID}/cloud_items`)
    .doc("alice_note")
    .set({
      userId: ALICE_UID,
      title: "Valid",
      itemType: "NOTE",
      textContent: "Body",
      mimeType: "text/plain",
      byteSize: 4,
      createdAt: created,
      updatedAt: created,
    });

  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/cloud_items`)
      .doc("alice_note")
      .update({
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});
