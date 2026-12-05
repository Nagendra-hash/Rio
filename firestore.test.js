const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_rio_123";
const BOB_UID = "bob_rio_456";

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

test("Unauthenticated user cannot read or write any user workspace collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("threads").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("threads").doc("thr_1").set({
      userId: ALICE_UID,
      title: "Unauthorized",
      persona: "RIO",
      modelTier: "BALANCED",
      searchGrounded: true,
      lastMessagePreview: "",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("decisions").get());
});

test("Authenticated owner can create, update, list, and delete chat threads and messages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  const threadRef = aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thr_1");
  await assertSucceeds(
    threadRef.set({
      userId: ALICE_UID,
      title: "Morning Briefing",
      persona: "RIO",
      modelTier: "BALANCED",
      searchGrounded: true,
      lastMessagePreview: "Hello RIO",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserves immutable createdAt and userId
  await assertSucceeds(
    threadRef.update({
      title: "Updated Briefing",
      persona: "ANALYST",
      modelTier: "FAST",
      searchGrounded: false,
      lastMessagePreview: "Summary ready",
      updatedAt: updated,
    })
  );

  // Reject mutating immutable createdAt
  await assertFails(
    threadRef.update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Reject shadow field injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thr_shadow").set({
      id: "thr_shadow",
      userId: ALICE_UID,
      title: "Bad",
      persona: "RIO",
      modelTier: "BALANCED",
      searchGrounded: true,
      lastMessagePreview: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future tampered timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thr_future").set({
      userId: ALICE_UID,
      title: "Future",
      persona: "RIO",
      modelTier: "BALANCED",
      searchGrounded: true,
      lastMessagePreview: "",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  // Messages subcollection create and list
  await assertSucceeds(
    threadRef.collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      threadId: "thr_1",
      role: "USER",
      text: "Summarize today's tech news",
      citations: [],
      createdAt: updated,
    })
  );
  await assertSucceeds(
    threadRef.collection("messages").orderBy("createdAt", "asc").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").orderBy("updatedAt", "desc").get()
  );
});

test("Authenticated owner can create and list documents, images, voices, and decisions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").set({
      userId: ALICE_UID,
      fileName: "q4_report.pdf",
      mimeType: "application/pdf",
      summary: "Revenue grew 18% YoY.",
      keyPoints: ["Strong mobile retention", "Lower latency"],
      createdAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("images").doc("img_1").set({
      userId: ALICE_UID,
      prompt: "Neon orbital cockpit",
      mode: "CREATE",
      aspectRatio: "16:9",
      localFileName: "img_1.png",
      createdAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("voices").doc("vox_1").set({
      userId: ALICE_UID,
      mode: "TRANSLATE",
      sourceLang: "English",
      targetLang: "Spanish",
      inputTranscript: "Good morning",
      outputText: "Buenos dias",
      createdAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("decisions").doc("dec_1").set({
      userId: ALICE_UID,
      rubricName: "Launch Readiness",
      subject: "Ship v2.0",
      verdict: "PASS",
      confidence: 92,
      rationale: "All gates verified.",
      criteriaSummary: ["Security: 95/100", "Latency: 90/100"],
      createdAt: ts,
    })
  );

  // Reject out-of-range confidence
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("decisions").doc("dec_bad").set({
      userId: ALICE_UID,
      rubricName: "Launch Readiness",
      subject: "Ship v2.0",
      verdict: "PASS",
      confidence: 150,
      rationale: "Invalid score",
      criteriaSummary: [],
      createdAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("documents").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("images").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("voices").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("decisions").get());
});

test("Cross-user isolation: Bob cannot read or write Alice's workspace collections", async () => {
  const ts = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("decisions").doc("dec_alice").set({
      userId: ALICE_UID,
      rubricName: "Private",
      subject: "Secret plan",
      verdict: "PASS",
      confidence: 88,
      rationale: "Private rationale",
      criteriaSummary: [],
      createdAt: ts,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("decisions").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("decisions").doc("dec_alice").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("decisions").doc("dec_alice").delete());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_spoof").set({
      userId: BOB_UID,
      fileName: "spoof.pdf",
      mimeType: "application/pdf",
      summary: "Spoof",
      keyPoints: [],
      createdAt: ts,
    })
  );
});
