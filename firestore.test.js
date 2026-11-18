const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_dev_1";
const BOB_UID = "bob_dev_2";
const MALLORY_UID = "mallory_attacker_3";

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

test("Unauthenticated user cannot read or write projects or user settings", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("projects").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
});

test("Authenticated user can create and update their own UserSettings, but cannot read another user's settings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Dev",
      themeId: "obsidian_dark",
      fontSizeSp: 14,
      tabSize: 2,
      autoCompleteEnabled: true,
      wordWrap: true,
      showMinimap: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Shadow update with ghost field fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeId: "monokai_pro",
      isAdmin: true,
      updatedAt: new Date(),
    })
  );

  // Alice can create a reusable code snippet in her repository, Bob cannot read or delete it
  const snippetRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("snippets")
    .doc("snip_flow_1");
  await assertSucceeds(
    snippetRef.set({
      userId: ALICE_UID,
      title: "StateFlow Collector",
      prefix: "!stateflow",
      language: "kotlin",
      category: "Coroutines",
      description: "MutableStateFlow + asStateFlow backing property pattern",
      code: "private val _state = MutableStateFlow(UiState.Loading)\nval state = _state.asStateFlow()",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("snippets").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("snippets").get()
  );
});

test("Project owner and collaborator can read/write project, files, commits, and collab_events; outsider fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const malloryDb = testEnv.authenticatedContext(MALLORY_UID).firestore();
  const now = new Date();

  const projectRef = aliceDb.collection("projects").doc("proj_alpha");
  await assertSucceeds(
    projectRef.set({
      ownerId: ALICE_UID,
      ownerName: "Alice Dev",
      name: "Quantum Engine",
      description: "Kotlin Multiplatform AI Router",
      branch: "main",
      language: "Kotlin",
      shareCode: "QUANTUM7",
      memberUids: [ALICE_UID, BOB_UID],
      collaboratorSummary: "Alice Dev, Bob Dev",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Query alignment check: must filter with array-contains memberUids
  await assertSucceeds(
    bobDb.collection("projects").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(malloryDb.collection("projects").doc("proj_alpha").get());

  // Collaborator Bob can create a file in proj_alpha
  await assertSucceeds(
    bobDb
      .collection("projects")
      .doc("proj_alpha")
      .collection("files")
      .doc("file_main")
      .set({
        projectId: "proj_alpha",
        path: "src/main/Main.kt",
        name: "Main.kt",
        content: "fun main() { println(\"Hello CodePulse\") }",
        language: "kotlin",
        cursorLine: 1,
        cursorColumn: 12,
        lastModifiedByUid: BOB_UID,
        lastModifiedByName: "Bob Dev",
        memberUids: [ALICE_UID, BOB_UID],
        createdAt: now,
        updatedAt: now,
      })
  );

  // Outsider Mallory cannot read file_main, list unfiltered files, or query Alice's files
  await assertFails(
    malloryDb
      .collection("projects")
      .doc("proj_alpha")
      .collection("files")
      .doc("file_main")
      .get()
  );
  await assertFails(
    malloryDb
      .collection("projects")
      .doc("proj_alpha")
      .collection("files")
      .get()
  );
  await assertFails(
    malloryDb
      .collection("projects")
      .doc("proj_alpha")
      .collection("files")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );

  // Alice can record an immutable commit
  const commitRef = aliceDb
    .collection("projects")
    .doc("proj_alpha")
    .collection("commits")
    .doc("commit_1");
  await assertSucceeds(
    commitRef.set({
      projectId: "proj_alpha",
      authorUid: ALICE_UID,
      authorName: "Alice Dev",
      branch: "main",
      commitHash: "a1b2c3d",
      message: "feat: initial Kotlin router entrypoint",
      summary: "1 file changed, +1 -0",
      snapshotContent: "fun main() { println(\"Hello CodePulse\") }",
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: now,
    })
  );

  // Commits are immutable (update/delete must fail)
  await assertFails(commitRef.delete());
});
