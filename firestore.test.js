const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const CHARLIE_UID = "charlie_uid_3";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("profiles").where("discoverable", "==", true).get());
  await assertFails(unauthDb.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
});

test("Private user account isolates PII to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      darkTheme: false,
      notificationsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial theme update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      darkTheme: true,
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      darkTheme: false,
      updatedAt: pastDate(1000),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(1000),
    })
  );
});

test("Public profiles support filtered directory search and block cross-user edits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("profiles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      username: "alice_dev",
      bio: "Hello Chiswe",
      avatarColor: 1,
      online: true,
      discoverable: true,
      lastSeenAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered list query succeeds; unfiltered query fails
  await assertSucceeds(bobDb.collection("profiles").where("discoverable", "==", true).get());
  await assertFails(bobDb.collection("profiles").get());

  // Cross-user profile overwrite denied
  await assertFails(
    bobDb.collection("profiles").doc(ALICE_UID).update({
      bio: "Hacked",
      updatedAt: pastDate(1000),
    })
  );

  // Invalid username characters rejected
  await assertFails(
    bobDb.collection("profiles").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      username: "Bob Invalid!",
      bio: "",
      avatarColor: 0,
      online: true,
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Direct & group chats enforce membership, pinning, and reject ghost fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("chats").doc("dm_alice_bob").set({
      chatType: "DIRECT",
      title: "",
      description: "",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      adminUids: [ALICE_UID, BOB_UID],
      pinnedByUids: [],
      mutedByUids: [],
      archivedByUids: [],
      typingUids: [],
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      publicChat: false,
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageSenderName: "",
      lastMessageType: "TEXT",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered member query succeeds; unfiltered query fails
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("chats").get());

  // Non-member cannot read private DM
  await assertFails(charlieDb.collection("chats").doc("dm_alice_bob").get());

  // Member can pin chat
  await assertSucceeds(
    bobDb.collection("chats").doc("dm_alice_bob").update({
      pinnedByUids: [BOB_UID],
      updatedAt: pastDate(1000),
    })
  );

  // Including @DocumentId `id` fails
  await assertFails(
    aliceDb.collection("chats").doc("dm_bad_id").set({
      id: "dm_bad_id",
      chatType: "DIRECT",
      title: "",
      description: "",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      adminUids: [ALICE_UID],
      pinnedByUids: [],
      mutedByUids: [],
      archivedByUids: [],
      typingUids: [],
      unreadCounts: {},
      publicChat: false,
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageSenderName: "",
      lastMessageType: "TEXT",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Broadcast channels restrict posting to admins while allowing subscribers to join and react", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(8000);

  await assertSucceeds(
    aliceDb.collection("chats").doc("chan_news").set({
      chatType: "CHANNEL",
      title: "Chiswe Updates",
      handle: "chiswe_news",
      description: "Official announcements",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID],
      adminUids: [ALICE_UID],
      pinnedByUids: [],
      mutedByUids: [],
      archivedByUids: [],
      typingUids: [],
      unreadCounts: { [ALICE_UID]: 0 },
      publicChat: true,
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageSenderName: "",
      lastMessageType: "TEXT",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Empty public channel messages query with publicChat filter succeeds
  await assertSucceeds(
    bobDb.collection("chats").doc("chan_news").collection("messages")
      .where("publicChat", "==", true).get()
  );

  // Bob joins public channel (adds only self)
  await assertSucceeds(
    bobDb.collection("chats").doc("chan_news").update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(5000),
    })
  );

  // Bob CANNOT add Charlie when joining
  await assertFails(
    bobDb.collection("chats").doc("chan_news").update({
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      updatedAt: pastDate(4000),
    })
  );

  // Admin Alice posts announcement
  await assertSucceeds(
    aliceDb.collection("chats").doc("chan_news").collection("messages").doc("msg_1").set({
      chatId: "chan_news",
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID],
      publicChat: true,
      messageType: "TEXT",
      text: "Welcome to Chiswe!",
      status: "SENT",
      deliveredToUids: [ALICE_UID],
      seenByUids: [ALICE_UID],
      reactions: {},
      edited: false,
      deleted: false,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  // Subscriber Bob CANNOT post in broadcast channel
  await assertFails(
    bobDb.collection("chats").doc("chan_news").collection("messages").doc("msg_2").set({
      chatId: "chan_news",
      senderId: BOB_UID,
      senderName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      publicChat: true,
      messageType: "TEXT",
      text: "Unauthorized post",
      status: "SENT",
      deliveredToUids: [BOB_UID],
      seenByUids: [BOB_UID],
      reactions: {},
      edited: false,
      deleted: false,
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Subscriber Bob CAN react to Alice's post
  await assertSucceeds(
    bobDb.collection("chats").doc("chan_news").collection("messages").doc("msg_1").update({
      reactions: { [BOB_UID]: "🔥" },
      updatedAt: pastDate(1000),
    })
  );

  // Subscriber Bob CANNOT edit Alice's post
  await assertFails(
    bobDb.collection("chats").doc("chan_news").collection("messages").doc("msg_1").update({
      text: "Tampered",
      edited: true,
      updatedAt: pastDate(1000),
    })
  );
});

test("Direct messages support edit, soft delete, read receipts, and prevent future timestamp spoofing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(8000);

  await assertSucceeds(
    aliceDb.collection("chats").doc("dm_1").set({
      chatType: "DIRECT",
      title: "",
      description: "",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      adminUids: [ALICE_UID, BOB_UID],
      pinnedByUids: [],
      mutedByUids: [],
      archivedByUids: [],
      typingUids: [],
      unreadCounts: {},
      publicChat: false,
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageSenderName: "",
      lastMessageType: "TEXT",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Empty subcollection query with memberUids filter succeeds
  await assertSucceeds(
    bobDb.collection("chats").doc("dm_1").collection("messages")
      .where("memberUids", "array-contains", BOB_UID).get()
  );

  await assertSucceeds(
    aliceDb.collection("chats").doc("dm_1").collection("messages").doc("m1").set({
      chatId: "dm_1",
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      publicChat: false,
      messageType: "TEXT",
      text: "Hey Bob!",
      status: "SENT",
      deliveredToUids: [ALICE_UID],
      seenByUids: [ALICE_UID],
      reactions: {},
      edited: false,
      deleted: false,
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Bob marks seen
  await assertSucceeds(
    bobDb.collection("chats").doc("dm_1").collection("messages").doc("m1").update({
      deliveredToUids: [ALICE_UID, BOB_UID],
      seenByUids: [ALICE_UID, BOB_UID],
      status: "SEEN",
      updatedAt: pastDate(3000),
    })
  );

  // Alice edits own message
  await assertSucceeds(
    aliceDb.collection("chats").doc("dm_1").collection("messages").doc("m1").update({
      text: "Hey Bob, how are you?",
      edited: true,
      updatedAt: pastDate(2000),
    })
  );

  // Alice soft-deletes own message
  await assertSucceeds(
    aliceDb.collection("chats").doc("dm_1").collection("messages").doc("m1").update({
      deleted: true,
      text: "",
      updatedAt: pastDate(1000),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("chats").doc("dm_1").collection("messages").doc("m_future").set({
      chatId: "dm_1",
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      publicChat: false,
      messageType: "TEXT",
      text: "Time travel",
      status: "SENT",
      deliveredToUids: [ALICE_UID],
      seenByUids: [ALICE_UID],
      reactions: {},
      edited: false,
      deleted: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
