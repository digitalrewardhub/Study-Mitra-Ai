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
const ADMIN_UID = "admin_001";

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

test("Unauthenticated user cannot read or write user profiles, projects, or usage logs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(unauthDb.collection("usage_logs").get());
  await assertFails(unauthDb.collection("admin_config").doc("global").get());
});

test("User profile creation, credit spend, privilege escalation prevention, and PII isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 2000);

  // Alice creates her own profile (no @DocumentId id field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "user",
      credits: 50,
      dailyVideosGenerated: 0,
      lastUsageDate: "2026-12-15",
      banned: false,
      preferredLanguage: "en",
      darkMode: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot read Alice's profile (PII isolation)
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Alice cannot grant herself free credits or elevate role
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      credits: 9999,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "admin",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice CAN spend credits (50 -> 45)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      credits: 45,
      dailyVideosGenerated: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Project and slide CRUD with strict cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").set({
      userId: ALICE_UID,
      title: "Indian Polity 25 MCQs",
      mode: "TEXT_TO_LONG_VIDEO",
      status: "DRAFT",
      language: "bilingual",
      aspectRatio: "RATIO_16_9",
      quality: "Q_720P",
      targetDurationSec: 300,
      estimatedDurationSec: 250,
      estimatedCredits: 10,
      voiceGender: "FEMALE",
      voiceSpeed: 1.0,
      pauseBetweenQuestionsSec: 4,
      backgroundTheme: "NAVY_GRID",
      musicStyle: "AMBIENT_STUDY",
      slideCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").collection("slides").doc("slide_1").set({
      userId: ALICE_UID,
      orderIndex: 0,
      slideType: "QUESTION",
      questionNumber: 1,
      title: "What is the capital of India?",
      optionA: "Mumbai",
      optionB: "New Delhi",
      optionC: "Lucknow",
      optionD: "Jaipur",
      correctOption: "B",
      explanation: "New Delhi is the capital of India.",
      thinkingTimerSec: 4,
      durationSec: 12,
      validationStatus: "VALID",
      backgroundStyle: "NAVY_GRID",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice can list her own projects and slides
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").collection("slides").get());

  // Bob cannot list or mutate Alice's projects or slides
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").collection("slides").doc("slide_1").get());
});

test("Admin config & email spoofing protection", async () => {
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: "shymji919@gmail.com",
    email_verified: false,
  }).firestore();
  const realAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "shymji919@gmail.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  const configPayload = {
    dailyVideoLimit: 20,
    defaultStarterCredits: 50,
    costPerMinuteCredits: 2,
    costPerAiImageCredits: 3,
    imageToVideoEnabled: true,
    textToVideoEnabled: true,
    questionToVideoEnabled: true,
    textToLongVideoEnabled: true,
    aiImageGenEnabled: true,
    activeTextModel: "gemini-4-hydrogen",
    activeImageModel: "gemini-nano-banana-2.1",
    maintenanceMode: false,
    updatedAt: now,
  };

  // Unverified email spoofing MUST fail
  await assertFails(spoofedAdminDb.collection("admin_config").doc("global").set(configPayload));

  // Verified admin succeeds
  await assertSucceeds(realAdminDb.collection("admin_config").doc("global").set(configPayload));

  // Regular user can read global config, cannot list or modify
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  await assertSucceeds(aliceDb.collection("admin_config").doc("global").get());
  await assertFails(aliceDb.collection("admin_config").doc("global").update({ dailyVideoLimit: 999, updatedAt: now }));
});

test("Usage logs: scoped user query succeeds, unfiltered query fails for non-admin", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("usage_logs").doc("log_1").set({
      userId: ALICE_UID,
      projectTitle: "GK Quiz",
      mode: "QUESTION_TO_VIDEO",
      modelUsed: "gemini-4-hydrogen",
      creditsCharged: 5,
      estimatedCostUsd: 0.02,
      status: "COMPLETED",
      durationSec: 60,
      createdAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("usage_logs").where("userId", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("usage_logs").get());
});
