const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require('@firebase/rules-unit-testing');
const { describe, it, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');

const PROJECT_ID = process.env.GCP_PROJECT || 'demo-no-project';
const [EMULATOR_HOST, EMULATOR_PORT_STR] = (
  process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085'
).split(':');
const EMULATOR_PORT = parseInt(EMULATOR_PORT_STR, 10);
const RULES = fs.readFileSync('firestore.rules', 'utf8');

let testEnv;

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

function validUserProfile(userId) {
  const now = pastDate();
  return {
    userId,
    displayName: 'Creador Studio',
    photoUrl: 'https://example.com/avatar.png',
    googlePhotosConnected: true,
    preferredPersistenceMode: 'GOOGLE_CLOUD',
    createdAt: now,
    updatedAt: now,
  };
}

function validGooglePhotosConnection(userId) {
  const now = pastDate();
  return {
    userId,
    connected: true,
    pickerMode: 'ANDROID_PHOTO_PICKER',
    lastImportedCount: 3,
    linkedAlbumLabel: 'Google Fotos',
    createdAt: now,
    updatedAt: now,
  };
}

function validStoryProject(userId) {
  const now = pastDate();
  return {
    userId,
    title: 'Reporte vecinal del puente',
    mode: 'REPORT',
    rawStoryPrompt: 'Obras concluidas el lunes por la tarde.',
    scriptText: 'Obras concluidas el lunes por la tarde.',
    exportStatus: 'DRAFT',
    totalDurationMs: 12000,
    sceneCount: 2,
    persistenceMode: 'GOOGLE_CLOUD',
    googlePhotosAlbumTag: 'Google Fotos',
    subtitleSettings: {
      fontSizeSp: 22,
      blockDurationSec: 2.6,
      maxWordsPerBlock: 6,
      maxLines: 2,
      blockGapSec: 0.25,
    },
    audioSettings: {
      voiceProfile: 'FEMALE',
      voiceSpeed: 1.0,
      targetDurationSec: 0.0,
      voiceVolume: 0.95,
      phrasePauseSec: 0.35,
      sceneSilenceSec: 0.45,
      musicStyle: 'NEWS',
      musicVolume: 0.14,
      autoDucking: true,
    },
    createdAt: now,
    updatedAt: now,
  };
}

function validStoryScene(userId, projectId) {
  const now = pastDate();
  return {
    userId,
    projectId,
    orderIndex: 0,
    title: 'Escena 1',
    narrationText: 'Registro del avance de obra.',
    mediaType: 'PHOTO',
    mediaProvider: 'GOOGLE_PHOTOS',
    googlePhotosMediaId: 'gp_item_123',
    googlePhotosAlbumName: 'Google Fotos',
    aiRecreationFlag: false,
    reportRenderLayout: 'MULTI_IMAGE_COLLAGE',
    secondaryMediaCount: 2,
    durationMs: 4500,
    createdAt: now,
    updatedAt: now,
  };
}

describe('CompressOS Studio Firestore Security Rules', () => {
  before(async () => {
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        rules: RULES,
        host: EMULATOR_HOST,
        port: EMULATOR_PORT,
      },
    });
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  after(async () => {
    if (testEnv) {
      await testEnv.cleanup();
    }
  });

  it('denies all unauthenticated reads and writes', async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    await assertFails(anonDb.collection('users').doc('alice').get());
    await assertFails(
      anonDb.collection('users').doc('alice').set(validUserProfile('alice'))
    );
    await assertFails(
      anonDb
        .collection('users')
        .doc('alice')
        .collection('projects')
        .doc('p1')
        .get()
    );
  });

  it('allows owner to create, read, and update UserProfile and blocks cross-user access or list', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const bobDb = testEnv.authenticatedContext('bob').firestore();

    await assertSucceeds(
      aliceDb.collection('users').doc('alice').set(validUserProfile('alice'))
    );
    await assertSucceeds(aliceDb.collection('users').doc('alice').get());

    // Partial owner update succeeds
    await assertSucceeds(
      aliceDb.collection('users').doc('alice').update({
        googlePhotosConnected: false,
        updatedAt: pastDate(500),
      })
    );

    // Bob cannot read or write Alice's profile
    await assertFails(bobDb.collection('users').doc('alice').get());
    await assertFails(
      bobDb
        .collection('users')
        .doc('alice')
        .update({ displayName: 'Hack', updatedAt: pastDate(500) })
    );
    // Listing /users is forbidden
    await assertFails(aliceDb.collection('users').get());

    // Immutable userId / createdAt / future timestamp checks
    await assertFails(
      aliceDb.collection('users').doc('alice').update({
        userId: 'bob',
        updatedAt: pastDate(500),
      })
    );
    await assertFails(
      aliceDb.collection('users').doc('alice').update({
        createdAt: pastDate(100),
        updatedAt: pastDate(100),
      })
    );
    await assertFails(
      aliceDb.collection('users').doc('alice').update({
        displayName: 'Future',
        updatedAt: new Date(Date.now() + 60000),
      })
    );
  });

  it('allows owner to persist Google Photos connection and blocks invalid pickerMode or other users', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const bobDb = testEnv.authenticatedContext('bob').firestore();
    const connRef = aliceDb
      .collection('users')
      .doc('alice')
      .collection('connections')
      .doc('google_photos');

    await assertSucceeds(connRef.set(validGooglePhotosConnection('alice')));
    await assertSucceeds(connRef.get());
    await assertSucceeds(
      aliceDb.collection('users').doc('alice').collection('connections').get()
    );

    await assertFails(
      bobDb
        .collection('users')
        .doc('alice')
        .collection('connections')
        .doc('google_photos')
        .get()
    );

    await assertFails(
      aliceDb
        .collection('users')
        .doc('alice')
        .collection('connections')
        .doc('bad_conn')
        .set({
          ...validGooglePhotosConnection('alice'),
          pickerMode: 'UNKNOWN_PICKER',
        })
    );
  });

  it('allows owner to create, update, and list StoryProjects and StoryScenes (with Reporte composite layout)', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const bobDb = testEnv.authenticatedContext('bob').firestore();

    const projRef = aliceDb
      .collection('users')
      .doc('alice')
      .collection('projects')
      .doc('proj_1');
    const sceneRef = projRef.collection('scenes').doc('scene_1');

    await assertSucceeds(projRef.set(validStoryProject('alice')));
    await assertSucceeds(sceneRef.set(validStoryScene('alice', 'proj_1')));

    // Empty and populated subcollection lists succeed for owner
    await assertSucceeds(
      aliceDb.collection('users').doc('alice').collection('projects').get()
    );
    await assertSucceeds(projRef.collection('scenes').get());

    // Partial update mirrors Kotlin CloudStoryRepository
    await assertSucceeds(
      sceneRef.update({
        reportRenderLayout: 'VIDEO_PLUS_IMAGE',
        secondaryMediaCount: 1,
        updatedAt: pastDate(500),
      })
    );

    // Cross-user isolation
    await assertFails(
      bobDb
        .collection('users')
        .doc('alice')
        .collection('projects')
        .doc('proj_1')
        .get()
    );
    await assertFails(
      bobDb
        .collection('users')
        .doc('alice')
        .collection('projects')
        .doc('proj_1')
        .collection('scenes')
        .doc('scene_1')
        .get()
    );

    // Invalid mode, layout, or stray @DocumentId 'id' rejected
    await assertFails(
      aliceDb
        .collection('users')
        .doc('alice')
        .collection('projects')
        .doc('proj_bad')
        .set({
          ...validStoryProject('alice'),
          mode: 'INVALID_MODE',
        })
    );
    await assertFails(
      aliceDb
        .collection('users')
        .doc('alice')
        .collection('projects')
        .doc('proj_bad_id')
        .set({
          id: 'proj_bad_id',
          ...validStoryProject('alice'),
        })
    );
    await assertFails(
      projRef.collection('scenes').doc('scene_bad').set({
        ...validStoryScene('alice', 'proj_1'),
        reportRenderLayout: 'INVALID_LAYOUT',
      })
    );
  });
});
