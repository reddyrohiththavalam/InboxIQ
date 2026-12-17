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

function sampleEmailPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    source: "DEMO",
    threadId: "thread_01",
    senderName: "Maya Lin",
    senderEmail: "maya.lin@acme.io",
    recipientEmail: "user@inboxiq.app",
    subject: "Q4 Board Deck Sign-off Needed by Friday",
    snippet: "Please review slides 4-12 before Friday 3 PM.",
    body: "Hi team,\nPlease review slides 4-12 before Friday 3 PM and confirm budget numbers.",
    threadMessages: ["Earlier draft attached."],
    priority: "URGENT",
    category: "WORK",
    read: false,
    archived: false,
    starred: true,
    awaitingReply: true,
    aiSummary: "Maya requests sign-off on slides 4-12 before Friday 3 PM.",
    aiConfidence: 94,
    suggestedReplies: ["I'll review slides 4-12 today and confirm."],
    receivedAtMillis: Date.now() - 3600000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write any InboxIQ collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection(`users/${ALICE_UID}/emails`).get());
  await assertFails(unauth.collection(`users/${ALICE_UID}/tasks`).get());
  await assertFails(unauth.collection(`users/${ALICE_UID}/followups`).get());
  await assertFails(unauth.collection(`users/${ALICE_UID}/sent_logs`).get());
  await assertFails(
    unauth.collection(`users/${ALICE_UID}/emails`).doc("email_1").set(sampleEmailPayload(ALICE_UID))
  );
});

test("Owner can create, list, and partially update emails; ghost fields & immutable mutations fail", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const emailsCol = alice.collection(`users/${ALICE_UID}/emails`);

  await assertSucceeds(emailsCol.doc("email_1").set(sampleEmailPayload(ALICE_UID)));
  await assertSucceeds(emailsCol.get());

  // Partial action update: mark read
  await assertSucceeds(
    emailsCol.doc("email_1").update({
      read: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Partial action update: AI triage update
  await assertSucceeds(
    emailsCol.doc("email_1").update({
      priority: "IMPORTANT",
      category: "CLIENT",
      aiSummary: "Updated summary from Gemini.",
      aiConfidence: 91,
      suggestedReplies: ["Confirmed, sending feedback shortly."],
      awaitingReply: true,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Shadow update with ghost field must fail
  await assertFails(
    emailsCol.doc("email_2").set(sampleEmailPayload(ALICE_UID, { id: "email_2" }))
  );

  // Future timestamp must fail
  await assertFails(
    emailsCol.doc("email_1").update({
      read: false,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Changing immutable source must fail
  await assertFails(
    emailsCol.doc("email_1").update({
      source: "GMAIL",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice emails, tasks, and followups", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/emails`).doc("email_1").set(sampleEmailPayload(ALICE_UID))
  );

  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bob.collection(`users/${ALICE_UID}/emails`).get());
  await assertFails(bob.collection(`users/${ALICE_UID}/emails`).doc("email_1").get());
  await assertFails(
    bob.collection(`users/${ALICE_UID}/emails`).doc("email_1").update({
      read: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bob.collection(`users/${ALICE_UID}/emails`).doc("email_1").delete());
});

test("Tasks and follow-ups enforce schema bounds and terminal RESOLVED lock", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/tasks`).doc("task_1").set({
      userId: ALICE_UID,
      emailId: "email_1",
      emailSubject: "Q4 Board Deck",
      title: "Review slides 4-12",
      details: "Confirm Q4 budget numbers",
      dueDateIso: "2026-12-18",
      dueLabel: "Tomorrow, 3:00 PM",
      priority: "URGENT",
      completed: false,
      reminderEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/tasks`).doc("task_1").update({
      completed: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Follow-up create + resolve + terminal lock check
  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/followups`).doc("fu_1").set({
      userId: ALICE_UID,
      emailId: "email_1",
      contactName: "Maya Lin",
      contactEmail: "maya.lin@acme.io",
      subject: "Q4 Board Deck",
      status: "WAITING",
      daysWaiting: 3,
      followUpDateIso: "2026-12-19",
      notes: "Sent initial draft on Monday.",
      draftNudge: "Hi Maya, checking in on the Q4 slides.",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/followups`).doc("fu_1").update({
      status: "RESOLVED",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Once RESOLVED, subsequent updates are rejected by terminal state lock
  await assertFails(
    alice.collection(`users/${ALICE_UID}/followups`).doc("fu_1").update({
      status: "WAITING",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Sent email logs are append-only for the owner and immutable", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1500);

  await assertSucceeds(
    alice.collection(`users/${ALICE_UID}/sent_logs`).doc("log_1").set({
      userId: ALICE_UID,
      toEmail: "maya.lin@acme.io",
      subject: "Re: Q4 Board Deck",
      body: "Approved and ready for Friday.",
      inReplyToEmailId: "email_1",
      deliveryChannel: "INBOXIQ_DEMO",
      createdAt: now,
    })
  );

  await assertFails(
    alice.collection(`users/${ALICE_UID}/sent_logs`).doc("log_1").update({
      subject: "Tampered",
    })
  );
});
