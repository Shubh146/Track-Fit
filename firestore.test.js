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

test("Unauthenticated user: cannot write or read user profile", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Runner",
      totalDistanceKm: 10.5,
      totalCalories: 600,
      totalWorkouts: 2,
      weeklyDistanceKm: 10.5,
      streakDays: 2,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner: can create and update user profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Runner",
      photoUrl: "https://example.com/alice.jpg",
      bio: "Marathon trainee",
      totalDistanceKm: 0.0,
      totalCalories: 0,
      totalWorkouts: 0,
      weeklyDistanceKm: 0.0,
      streakDays: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalDistanceKm: 5.2,
      totalCalories: 320,
      totalWorkouts: 1,
      weeklyDistanceKm: 5.2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot update Alice's profile
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Workouts: Owner creates workout, others can view and like", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("workouts").doc("run_1").set({
      workoutId: "run_1",
      userId: ALICE_UID,
      userName: "Alice Runner",
      userPhotoUrl: "https://example.com/alice.jpg",
      title: "Morning 5K AI Run",
      distanceKm: 5.0,
      durationSeconds: 1600,
      caloriesBurned: 310,
      avgPace: "5:20",
      routePointsJson: "[]",
      aiCoachFeedback: "Great steady cadence!",
      likesCount: 0,
      likedByUserIds: [],
      createdAt: created,
    })
  );

  // Bob can read Alice's workout (social feed)
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(bobDb.collection("workouts").doc("run_1").get());

  // Bob can like the workout
  await assertSucceeds(
    bobDb.collection("workouts").doc("run_1").update({
      likesCount: 1,
      likedByUserIds: [BOB_UID],
    })
  );

  // Bob cannot delete Alice's workout
  await assertFails(bobDb.collection("workouts").doc("run_1").delete());

  // Alice can delete her own workout
  await assertSucceeds(aliceDb.collection("workouts").doc("run_1").delete());
});

test("Meals: Private to user, others cannot read or write", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("meals").doc("meal_1").set({
      mealId: "meal_1",
      userId: ALICE_UID,
      foodName: "Oatmeal with Blueberries and Protein Powder",
      calories: 450,
      proteinGrams: 30,
      carbsGrams: 55,
      fatGrams: 8,
      aiAnalysis: "Nutritionally balanced high-protein post-run breakfast",
      photoUri: "content://media/1",
      createdAt: created,
    })
  );

  // Alice can read her meal
  await assertSucceeds(aliceDb.collection("meals").doc("meal_1").get());

  // Bob cannot read Alice's meal
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("meals").doc("meal_1").get());
  await assertFails(bobDb.collection("meals").where("userId", "==", ALICE_UID).get());
});
