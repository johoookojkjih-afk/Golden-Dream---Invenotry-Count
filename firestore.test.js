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
const CHARLIE_UID = "charlie_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const adminTimestamp = () => new Date();

function buildItemPayload(overrides = {}) {
  const now = adminTimestamp();
  return {
    workspaceId: "ws_alice",
    warehouseId: "wh_main",
    warehouseName: "Main Warehouse",
    name: "Thermal Labels",
    sku: "LBL-400",
    category: "Packaging",
    subCategory: "Labels",
    specifications: "4x6 inch direct thermal, 500 labels/roll",
    location: "Shelf A2",
    uom: "rolls",
    qtyOfPkg: 12,
    inStockQty: 40,
    notes: "4x6 shipping labels",
    updatedByUid: ALICE_UID,
    updatedByName: "Alice",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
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

async function seedWorkspaceAndItem() {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const now = adminTimestamp();
    await db.collection("workspaces").doc("ws_alice").set({
      name: "Alice Depot",
      ownerId: ALICE_UID,
      joinCode: "ABC123",
      memberUids: [ALICE_UID],
      memberCount: 1,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("workspaceInvites").doc("ABC123").set({
      workspaceId: "ws_alice",
      workspaceName: "Alice Depot",
      ownerId: ALICE_UID,
      createdAt: now,
    });
    await db
      .collection("workspaces")
      .doc("ws_alice")
      .collection("warehouses")
      .doc("wh_main")
      .set({
        workspaceId: "ws_alice",
        code: "WH-01",
        name: "Main Warehouse",
        location: "Building A · Zone 1",
        managerName: "Alice",
        isDefault: true,
        notes: "Primary hub",
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        createdAt: now,
        updatedAt: now,
      });
    await db
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .set(buildItemPayload());
  });
}

test("Unauthenticated user: cannot read workspaces, warehouses, or items", async () => {
  await seedWorkspaceAndItem();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("workspaces").get());
  await assertFails(
    unauthDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("warehouses")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .get()
  );
  await assertFails(unauthDb.collection("workspaceInvites").doc("ABC123").get());
});

test("Invite codes: cannot be listed even by signed-in users, but get by exact code succeeds", async () => {
  await seedWorkspaceAndItem();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("workspaceInvites").get());
  await assertSucceeds(bobDb.collection("workspaceInvites").doc("ABC123").get());
});

test("Cross-user isolation: non-member cannot read or write another team's workspace, warehouses, or items", async () => {
  await seedWorkspaceAndItem();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  await assertFails(charlieDb.collection("workspaces").doc("ws_alice").get());
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("warehouses")
      .get()
  );
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .update({
        inStockQty: 99,
        updatedByUid: CHARLIE_UID,
        updatedByName: "Charlie",
        updatedAt: adminTimestamp(),
      })
  );
});

test("Warehouses: Owner/Supervisor can add, modify, and delete warehouse; regular member & non-member blocked", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = adminTimestamp();

  // Add Bob as a regular worker member
  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      updatedAt: now,
    })
  );

  const bobWhRef = bobDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("warehouses")
    .doc("wh_raw_bob");
  await assertFails(
    bobWhRef.set({
      workspaceId: "ws_alice",
      code: "WH-BOB",
      name: "Unauthorized Depot",
      location: "Yard",
      managerName: "Bob",
      isDefault: false,
      notes: "",
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      createdAt: now,
      updatedAt: now,
    })
  );

  const whRef = aliceDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("warehouses")
    .doc("wh_raw");

  await assertSucceeds(
    whRef.set({
      workspaceId: "ws_alice",
      code: "WH-RAW",
      name: "Raw Materials Store",
      location: "North Wing, Gate 4",
      managerName: "Tariq",
      isDefault: false,
      notes: "Bulk incoming pallets",
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular worker Bob can read warehouses, but cannot modify or delete
  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").collection("warehouses").get()
  );
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("warehouses")
      .doc("wh_raw")
      .update({
        name: "Worker Hijack Store",
        updatedByUid: BOB_UID,
        updatedByName: "Bob",
        updatedAt: adminTimestamp(),
      })
  );
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("warehouses")
      .doc("wh_raw")
      .delete()
  );

  // Modify warehouse as Owner
  await assertSucceeds(
    whRef.update({
      name: "Raw Materials & Metals Store",
      location: "North Wing, Gate 5",
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: adminTimestamp(),
    })
  );

  // Non-member cannot delete
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("warehouses")
      .doc("wh_raw")
      .delete()
  );

  // Regular worker Bob cannot delete items either
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .delete()
  );

  // Promoted Supervisor CAN modify & delete warehouse
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      supervisorUids: [BOB_UID],
      updatedAt: adminTimestamp(),
    })
  );
  await assertSucceeds(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("warehouses")
      .doc("wh_raw")
      .update({
        notes: "Verified by supervisor",
        updatedByUid: BOB_UID,
        updatedByName: "Bob",
        updatedAt: adminTimestamp(),
      })
  );
  await assertSucceeds(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("warehouses")
      .doc("wh_raw")
      .delete()
  );
});

test("Team collaboration & read-only master: Bob can read synced items and sync warehouse assignment, but cannot create items or edit inStockQty", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      updatedAt: adminTimestamp(),
    })
  );

  await assertSucceeds(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .get()
  );

  // Mobile clients cannot create new inventory master items (reserved for sync.py Admin SDK)
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("manual_item_denied")
      .set(buildItemPayload())
  );

  // Mobile clients cannot mutate read-only ERP closing balance inStockQty or master fields
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .update({
        inStockQty: 45,
        updatedByUid: BOB_UID,
        updatedByName: "Bob",
        updatedAt: adminTimestamp(),
      })
  );

  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .update({
        name: "Tampered Name",
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        updatedAt: adminTimestamp(),
      })
  );

  // Member CAN sync warehouse reassignment when a depot is renamed or deleted
  await assertSucceeds(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .update({
        warehouseId: "wh_east",
        warehouseName: "East Annex",
        updatedByUid: BOB_UID,
        updatedByName: "Bob",
        updatedAt: adminTimestamp(),
      })
  );
});

test("Shadow update & identity spoofing: ghost fields, price fields, and ownerId tampering are rejected", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .update({
        physicalCountQty: 50,
        unitPrice: 99.9,
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        lastCountedAt: adminTimestamp(),
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        updatedAt: adminTimestamp(),
      })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").update({
      ownerId: BOB_UID,
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      updatedAt: adminTimestamp(),
    })
  );
});

test("Activity log: workspace member can append log, nobody can update or delete logs", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const actRef = aliceDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("activity")
    .doc("act_1");

  await assertSucceeds(
    actRef.set({
      workspaceId: "ws_alice",
      itemId: "item_1",
      itemName: "Thermal Labels",
      action: "RESTOCKED",
      delta: 5,
      resultingQty: 45,
      actorUid: ALICE_UID,
      actorName: "Alice",
      createdAt: adminTimestamp(),
    })
  );

  await assertFails(actRef.update({ delta: 999 }));
  await assertFails(actRef.delete());
});

test("CountHistory: member can create & read immutable snapshot, non-member blocked, updates/deletes/tampering rejected", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = adminTimestamp();

  const histRef = aliceDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("countHistory")
    .doc("hist_1");

  await assertSucceeds(
    histRef.set({
      workspaceId: "ws_alice",
      itemId: "item_1",
      sku: "LBL-400",
      itemName: "Thermal Labels",
      uom: "rolls",
      erpClosingBalance: 40,
      physicalCountQty: 35,
      variance: -5,
      status: "SHORT",
      warehouseBreakdown: [
        { warehouseId: "wh_main", warehouseName: "Main Warehouse", quantity: 25, uom: "rolls" },
        { warehouseId: "wh_east", warehouseName: "East Annex", quantity: 10, uom: "rolls" },
      ],
      locationBreakdown: [
        { locationName: "Location A", warehouseId: "wh_main", warehouseName: "Main Warehouse", quantity: 25, uom: "rolls" },
        { locationName: "Location B", warehouseId: "wh_east", warehouseName: "East Annex", quantity: 10, uom: "rolls" },
      ],
      batchBreakdown: [
        {
          batchNumber: "LOT-2026-A",
          receivedDate: "2026-01-20",
          manufactureDate: "2026-01-15",
          expiryDate: "2027-01-15",
          warehouseId: "wh_main",
          warehouseName: "Main Warehouse",
          quantity: 25,
          uom: "rolls",
          expiryStatus: "Valid",
        },
        {
          batchNumber: "LOT-2026-B",
          receivedDate: "2026-02-05",
          manufactureDate: "",
          expiryDate: "",
          warehouseId: "wh_east",
          warehouseName: "East Annex",
          quantity: 10,
          uom: "rolls",
          expiryStatus: "No Expiry / By Received Date",
        },
      ],
      countedByUid: ALICE_UID,
      countedByName: "Alice",
      notes: "Recounted shelf A2",
      countedAt: now,
    })
  );

  // Member can read/list
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").collection("countHistory").get()
  );

  // Non-member blocked from reading or creating
  await assertFails(
    charlieDb.collection("workspaces").doc("ws_alice").collection("countHistory").get()
  );
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_charlie")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        sku: "LBL-400",
        itemName: "Thermal Labels",
        uom: "rolls",
        erpClosingBalance: 40,
        physicalCountQty: 40,
        variance: 0,
        status: "MATCH",
        warehouseBreakdown: [],
        locationBreakdown: [],
        batchBreakdown: [],
        countedByUid: CHARLIE_UID,
        countedByName: "Charlie",
        notes: "",
        countedAt: now,
      })
  );

  // Reject inconsistent variance or spoofed countedByUid or invalid status
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_bad_var")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        sku: "LBL-400",
        itemName: "Thermal Labels",
        uom: "rolls",
        erpClosingBalance: 40,
        physicalCountQty: 35,
        variance: 0,
        status: "SHORT",
        warehouseBreakdown: [],
        locationBreakdown: [],
        batchBreakdown: [],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        notes: "",
        countedAt: now,
      })
  );

  // Reject invalid keys inside locationBreakdown
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_bad_loc")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        sku: "LBL-400",
        itemName: "Thermal Labels",
        uom: "rolls",
        erpClosingBalance: 40,
        physicalCountQty: 40,
        variance: 0,
        status: "MATCH",
        warehouseBreakdown: [],
        locationBreakdown: [{ locationName: "A", unitPrice: 99 }],
        batchBreakdown: [],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        notes: "",
        countedAt: now,
      })
  );

  // Immutable: update & delete must always fail
  await assertFails(histRef.update({ physicalCountQty: 40, variance: 0, status: "MATCH" }));
  await assertFails(histRef.delete());
});

test("Batches: member can create/edit lots; only Owner/Supervisor can delete batches; non-member blocked", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = adminTimestamp();

  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      updatedAt: now,
    })
  );

  const batchRef = aliceDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("batches")
    .doc("batch_1");

  await assertSucceeds(
    batchRef.set({
      workspaceId: "ws_alice",
      itemId: "item_1",
      itemName: "Thermal Labels",
      sku: "LBL-400",
      warehouseId: "wh_main",
      warehouseName: "Main Warehouse",
      batchNumber: "LOT-2026-A",
      receivedDate: "2026-01-20",
      manufactureDate: "2026-01-15",
      expiryDate: "2027-01-15",
      quantity: 40,
      uom: "kg",
      notes: "Drum lot 1",
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Received date ONLY (blank manufactureDate & expiryDate) succeeds
  const noExpiryBatchRef = bobDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("batches")
    .doc("batch_no_exp");

  await assertSucceeds(
    noExpiryBatchRef.set({
      workspaceId: "ws_alice",
      itemId: "item_1",
      itemName: "Thermal Labels",
      sku: "LBL-400",
      warehouseId: "wh_main",
      warehouseName: "Main Warehouse",
      batchNumber: "LOT-RCV-ONLY",
      receivedDate: "2026-03-10",
      manufactureDate: "",
      expiryDate: "",
      quantity: 120,
      uom: "rolls",
      notes: "Non-perishable label stock",
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .get()
  );

  await assertSucceeds(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_1")
      .update({
        quantity: 35,
        uom: "drums",
        receivedDate: "2026-01-22",
        expiryDate: "",
        warehouseId: "wh_cold",
        warehouseName: "Cold Room",
        updatedByUid: BOB_UID,
        updatedByName: "Bob",
        updatedAt: adminTimestamp(),
      })
  );

  // Regular worker Bob cannot delete batches; Owner Alice can
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_1")
      .delete()
  );
  await assertSucceeds(batchRef.delete());
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_no_exp")
      .delete()
  );
});

test("Physical Count: member can record & clear physicalCountQty and multi-location counts without altering inStockQty", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  // Seed a minimal external Access-synced doc with empty warehouseId and no createdAt
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("ext_access_1")
      .set({
        workspaceId: "ws_alice",
        warehouseId: "",
        warehouseName: "",
        name: "Access Synced Solvent 溶剂",
        sku: "ACC-99",
        uom: "kg",
        inStockQty: 100,
      });
  });

  // Member can record physicalCountQty + multi-location breakdown on external doc
  const extRef = aliceDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("items")
    .doc("ext_access_1");

  await assertSucceeds(
    extRef.update({
      physicalCountQty: 96,
      countNotes: "Verified drum rack labels",
      locationCounts: [
        { locationName: "Location A", warehouseId: "wh_main", warehouseName: "Main Warehouse", quantity: 56, uom: "kg" },
        { locationName: "Location B", warehouseId: "", warehouseName: "", quantity: 40, uom: "kg" },
      ],
      countedByUid: ALICE_UID,
      countedByName: "Alice",
      lastCountedAt: adminTimestamp(),
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: adminTimestamp(),
    })
  );

  // Reject oversized countNotes (> 300 chars)
  await assertFails(
    extRef.update({
      physicalCountQty: 96,
      countNotes: "n".repeat(301),
      countedByUid: ALICE_UID,
      countedByName: "Alice",
      lastCountedAt: adminTimestamp(),
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: adminTimestamp(),
    })
  );

  // Member can clear physicalCountQty & locationCounts back to null/[]
  await assertSucceeds(
    extRef.update({
      physicalCountQty: null,
      countNotes: "",
      locationCounts: [],
      countedByUid: "",
      countedByName: "",
      lastCountedAt: null,
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: adminTimestamp(),
    })
  );

  // Reject negative physicalCountQty
  await assertFails(
    extRef.update({
      physicalCountQty: -5,
      countedByUid: ALICE_UID,
      countedByName: "Alice",
      lastCountedAt: adminTimestamp(),
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: adminTimestamp(),
    })
  );

  // Reject unknown keys in locationCounts
  await assertFails(
    extRef.update({
      physicalCountQty: 50,
      locationCounts: [{ locationName: "Bay 1", extraField: "bad" }],
      countedByUid: ALICE_UID,
      countedByName: "Alice",
      lastCountedAt: adminTimestamp(),
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: adminTimestamp(),
    })
  );

  // Reject physicalCount update that tries to alter inStockQty without full valid ERP item
  await assertFails(
    extRef.update({
      physicalCountQty: 90,
      inStockQty: 90,
      countedByUid: ALICE_UID,
      countedByName: "Alice",
      lastCountedAt: adminTimestamp(),
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: adminTimestamp(),
    })
  );

  // Non-member blocked
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("ext_access_1")
      .update({
        physicalCountQty: 50,
        countedByUid: CHARLIE_UID,
        countedByName: "Charlie",
        lastCountedAt: adminTimestamp(),
        updatedByUid: CHARLIE_UID,
        updatedByName: "Charlie",
        updatedAt: adminTimestamp(),
      })
  );
});

test("3-Decimal Float Quantities: accepts 0.001-precision physical counts, batches, and CountHistory variance tolerance", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = adminTimestamp();

  // Item with fractional ERP closing balance synced by Access
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_dec")
      .set(
        buildItemPayload({
          sku: "AER00001",
          name: "Solvent Catalyst",
          uom: "kg",
          inStockQty: 40.0,
        })
      );
  });

  // Member saves 3-decimal physicalCountQty + fractional locationCounts
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_dec")
      .update({
        physicalCountQty: 45.55,
        locationCounts: [
          { locationName: "Drum A", warehouseId: "wh_main", warehouseName: "Main Warehouse", quantity: 33.175, uom: "kg" },
          { locationName: "Drum B", warehouseId: "wh_main", warehouseName: "Main Warehouse", quantity: 12.375, uom: "kg" },
        ],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        lastCountedAt: now,
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        updatedAt: now,
      })
  );

  // Member saves 0.001-precision batch quantity
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_dec")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_dec",
        itemName: "Solvent Catalyst",
        sku: "AER00001",
        warehouseId: "wh_main",
        warehouseName: "Main Warehouse",
        batchNumber: "LOT-DEC-01",
        receivedDate: "2026-04-01",
        manufactureDate: "",
        expiryDate: "",
        quantity: 12.375,
        uom: "kg",
        notes: "Precision scale",
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        createdAt: now,
        updatedAt: now,
      })
  );

  // CountHistory float variance within [-0.002, +0.002] tolerance succeeds
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_dec_ok")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_dec",
        sku: "AER00001",
        itemName: "Solvent Catalyst",
        uom: "kg",
        erpClosingBalance: 40.0,
        physicalCountQty: 45.55,
        variance: 5.55,
        status: "EXTRA",
        warehouseBreakdown: [
          { warehouseId: "wh_main", warehouseName: "Main Warehouse", quantity: 45.55, uom: "kg" },
        ],
        locationBreakdown: [
          { locationName: "Drum A", warehouseId: "wh_main", warehouseName: "Main Warehouse", quantity: 33.175, uom: "kg" },
          { locationName: "Drum B", warehouseId: "wh_main", warehouseName: "Main Warehouse", quantity: 12.375, uom: "kg" },
        ],
        batchBreakdown: [
          {
            batchNumber: "LOT-DEC-01",
            receivedDate: "2026-04-01",
            manufactureDate: "",
            expiryDate: "",
            warehouseId: "wh_main",
            warehouseName: "Main Warehouse",
            quantity: 12.375,
            uom: "kg",
            expiryStatus: "No Expiry / By Received Date",
          },
        ],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        notes: "Decimal verification",
        countedAt: now,
      })
  );

  // CountHistory variance outside float tolerance fails
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_dec_bad")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_dec",
        sku: "AER00001",
        itemName: "Solvent Catalyst",
        uom: "kg",
        erpClosingBalance: 40.0,
        physicalCountQty: 45.55,
        variance: 5.6,
        status: "EXTRA",
        warehouseBreakdown: [],
        locationBreakdown: [],
        batchBreakdown: [],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        notes: "",
        countedAt: now,
      })
  );
});

test("Team Chat Messages: member can post & read immutable messages with tags/taggedItems; invalid tags, empty messages, spoofing, mutation, and non-members blocked", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = adminTimestamp();

  const msgRef = aliceDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("messages")
    .doc("msg_1");

  await assertSucceeds(
    msgRef.set({
      workspaceId: "ws_alice",
      senderUid: ALICE_UID,
      senderName: "Alice",
      text: "@Bob please recount AER00001",
      tag: "Shortage Alert",
      taggedItems: [
        {
          itemId: "item_1",
          sku: "LBL-400",
          itemName: "Thermal Labels",
          uom: "rolls",
          erpClosingBalance: 40,
          physicalCountQty: 35.5,
        },
      ],
      createdAt: now,
    })
  );

  // Blank text with taggedItems is allowed
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_tag_only")
      .set({
        workspaceId: "ws_alice",
        senderUid: ALICE_UID,
        senderName: "Alice",
        text: "",
        tag: "Urgent",
        taggedItems: [
          {
            itemId: "item_1",
            sku: "LBL-400",
            itemName: "Thermal Labels",
            uom: "rolls",
            erpClosingBalance: 40,
            physicalCountQty: null,
          },
        ],
        createdAt: now,
      })
  );

  // Member can list messages
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").collection("messages").get()
  );

  // Invalid priority tag rejected
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_bad_tag")
      .set({
        workspaceId: "ws_alice",
        senderUid: ALICE_UID,
        senderName: "Alice",
        text: "Check lot",
        tag: "InvalidPriority",
        taggedItems: [],
        createdAt: now,
      })
  );

  // Both blank text and empty taggedItems rejected
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_empty")
      .set({
        workspaceId: "ws_alice",
        senderUid: ALICE_UID,
        senderName: "Alice",
        text: "",
        tag: "Note",
        taggedItems: [],
        createdAt: now,
      })
  );

  // Spoofed senderUid rejected
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_spoof")
      .set({
        workspaceId: "ws_alice",
        senderUid: BOB_UID,
        senderName: "Bob",
        text: "Spoofed message",
        tag: "Note",
        taggedItems: [],
        createdAt: now,
      })
  );

  // Messages cannot be edited, and only the sender (active member) can delete their own message
  await assertFails(msgRef.update({ text: "Edited text" }));

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  // Another workspace member cannot delete Alice's message
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_1")
      .delete()
  );

  // Non-member blocked from reading, writing, or deleting messages
  await assertFails(
    charlieDb.collection("workspaces").doc("ws_alice").collection("messages").get()
  );
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_1")
      .delete()
  );
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_charlie")
      .set({
        workspaceId: "ws_alice",
        senderUid: CHARLIE_UID,
        senderName: "Charlie",
        text: "Intruder",
        tag: "Note",
        taggedItems: [],
        createdAt: now,
      })
  );

  // Sender (Alice) CAN delete her own message
  await assertSucceeds(msgRef.delete());
});

test("Package Summary: accepts optional packageSummary across items, locations, batches, and countHistory; rejects oversized strings", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = adminTimestamp();

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .update({
        physicalCountQty: 600,
        packageSummary: "2 Ctn × 300 = 600 pcs",
        locationCounts: [
          {
            locationName: "Rack A1",
            warehouseId: "wh_main",
            warehouseName: "Main Warehouse",
            quantity: 600,
            uom: "pcs",
            packageSummary: "2 Ctn × 300 = 600 pcs",
          },
        ],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        lastCountedAt: now,
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        updatedAt: now,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_pkg_1")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        itemName: "Thermal Labels",
        sku: "LBL-400",
        warehouseId: "wh_main",
        warehouseName: "Main Warehouse",
        batchNumber: "LOT-PKG-01",
        receivedDate: "2026-05-01",
        manufactureDate: "",
        expiryDate: "",
        quantity: 112,
        uom: "kg",
        packageSummary: "4 Drum × 25.5 + 10 = 112 kg",
        notes: "Drums counted",
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        createdAt: now,
        updatedAt: now,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_pkg_1")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        sku: "LBL-400",
        itemName: "Thermal Labels",
        uom: "rolls",
        erpClosingBalance: 40,
        physicalCountQty: 600,
        variance: 560,
        status: "EXTRA",
        packageSummary: "2 Ctn × 300 = 600 pcs",
        warehouseBreakdown: [],
        locationBreakdown: [
          {
            locationName: "Rack A1",
            warehouseId: "wh_main",
            warehouseName: "Main Warehouse",
            quantity: 600,
            uom: "pcs",
            packageSummary: "2 Ctn × 300 = 600 pcs",
          },
        ],
        batchBreakdown: [
          {
            batchNumber: "LOT-PKG-01",
            receivedDate: "2026-05-01",
            manufactureDate: "",
            expiryDate: "",
            warehouseId: "wh_main",
            warehouseName: "Main Warehouse",
            quantity: 112,
            uom: "kg",
            expiryStatus: "No Expiry / By Received Date",
            packageSummary: "4 Drum × 25.5 + 10 = 112 kg",
          },
        ],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        notes: "Package multiplier count",
        countedAt: now,
      })
  );

  // Oversized packageSummary > 300 chars on items rejected
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("items")
      .doc("item_1")
      .update({
        physicalCountQty: 600,
        packageSummary: "x".repeat(301),
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        lastCountedAt: now,
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        updatedAt: now,
      })
  );

  // Oversized packageSummary > 160 chars on batches rejected
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_pkg_bad")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        itemName: "Thermal Labels",
        sku: "LBL-400",
        warehouseId: "wh_main",
        warehouseName: "Main Warehouse",
        batchNumber: "LOT-PKG-BAD",
        receivedDate: "2026-05-01",
        manufactureDate: "",
        expiryDate: "",
        quantity: 50,
        uom: "kg",
        packageSummary: "x".repeat(161),
        notes: "",
        updatedByUid: ALICE_UID,
        updatedByName: "Alice",
        createdAt: now,
        updatedAt: now,
      })
  );
});

test("Audit Controls: owner can toggle blindCountMode and manage countSessions; non-owner member blocked", async () => {
  await seedWorkspaceAndItem();
  const now = new Date(Date.now() - 1000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const wsRef = aliceDb.collection("workspaces").doc("ws_alice");
  const bobWsRef = bobDb.collection("workspaces").doc("ws_alice");

  // Owner can toggle blindCountMode
  await assertSucceeds(
    wsRef.update({
      blindCountMode: true,
      updatedAt: now,
    })
  );

  // Non-owner member cannot toggle blindCountMode or change active session fields
  await assertFails(
    bobWsRef.update({
      blindCountMode: false,
      updatedAt: now,
    })
  );

  const sessionRef = wsRef.collection("countSessions").doc("sess_nov_2026");
  const bobSessionRef = bobWsRef.collection("countSessions").doc("sess_bob_2026");

  // Non-owner member cannot create a countSession
  await assertFails(
    bobSessionRef.set({
      workspaceId: "ws_alice",
      title: "Unauthorized Session",
      status: "ACTIVE",
      scopeWarehouseId: "",
      scopeWarehouseName: "",
      scopeCategory: "",
      totalTargetSkus: 1,
      startedByUid: BOB_UID,
      startedByName: "Bob",
      lockedByUid: "",
      lockedByName: "",
      startedAt: now,
      updatedAt: now,
    })
  );

  // Owner can create ACTIVE countSession and activate it on workspace
  await assertSucceeds(
    sessionRef.set({
      workspaceId: "ws_alice",
      title: "Nov 2026 Full Stocktake",
      status: "ACTIVE",
      scopeWarehouseId: "",
      scopeWarehouseName: "",
      scopeCategory: "",
      totalTargetSkus: 1,
      startedByUid: ALICE_UID,
      startedByName: "Alice",
      lockedByUid: "",
      lockedByName: "",
      startedAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    wsRef.update({
      activeSessionId: "sess_nov_2026",
      activeSessionTitle: "Nov 2026 Full Stocktake",
      activeSessionStatus: "ACTIVE",
      activeSessionScopeWarehouseId: "",
      activeSessionScopeWarehouseName: "",
      activeSessionScopeCategory: "",
      activeSessionStartedAt: now,
      activeSessionLockedAt: null,
      updatedAt: now,
    })
  );

  // Members can read countSessions
  await assertSucceeds(bobWsRef.collection("countSessions").get());

  // Non-owner member cannot lock or delete countSession
  await assertFails(
    bobWsRef.collection("countSessions").doc("sess_nov_2026").update({
      status: "LOCKED",
      lockedByUid: BOB_UID,
      lockedByName: "Bob",
      lockedAt: now,
      updatedAt: now,
    })
  );
  await assertFails(sessionRef.delete());

  // Owner can lock then unlock countSession
  await assertSucceeds(
    sessionRef.update({
      status: "LOCKED",
      lockedByUid: ALICE_UID,
      lockedByName: "Alice",
      lockedAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    sessionRef.update({
      status: "ACTIVE",
      lockedByUid: "",
      lockedByName: "",
      lockedAt: null,
      updatedAt: now,
    })
  );
});

test("Locked Count Session: blocks items physical count (Action A) and countHistory creates, while allowing warehouse reassignment (Action B)", async () => {
  await seedWorkspaceAndItem();
  const now = new Date(Date.now() - 1000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      activeSessionId: "sess_locked",
      activeSessionTitle: "Locked Audit",
      activeSessionStatus: "LOCKED",
    });
    await db.collection("workspaces").doc("ws_alice").collection("warehouses").doc("wh_cold").set({
      workspaceId: "ws_alice",
      code: "WH-02",
      name: "Cold Storage",
      location: "Zone B",
      managerName: "Bob",
      isDefault: false,
      notes: "",
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("workspaces").doc("ws_alice").collection("batches").doc("batch_locked").set({
      workspaceId: "ws_alice",
      itemId: "item_1",
      itemName: "Thermal Labels",
      sku: "LBL-400",
      warehouseId: "wh_main",
      warehouseName: "Main Warehouse",
      batchNumber: "LOT-LOCKED",
      receivedDate: "2026-01-20",
      manufactureDate: "",
      expiryDate: "",
      quantity: 40,
      uom: "rolls",
      notes: "",
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const itemRef = bobDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1");

  // Action A (Physical Count) MUST fail while activeSessionStatus == 'LOCKED'
  await assertFails(
    itemRef.update({
      physicalCountQty: 40,
      goodCountQty: 40,
      damagedCountQty: 0,
      countSessionId: "sess_locked",
      countSessionTitle: "Locked Audit",
      countedByUid: BOB_UID,
      countedByName: "Bob",
      lastCountedAt: now,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );

  // Batch create, update, and delete MUST fail while session is LOCKED (even for Owner)
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_new_locked")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        itemName: "Thermal Labels",
        sku: "LBL-400",
        warehouseId: "wh_main",
        warehouseName: "Main Warehouse",
        batchNumber: "LOT-NEW",
        receivedDate: "2026-02-01",
        manufactureDate: "",
        expiryDate: "",
        quantity: 10,
        uom: "rolls",
        notes: "",
        updatedByUid: BOB_UID,
        updatedByName: "Bob",
        createdAt: now,
        updatedAt: now,
      })
  );
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_locked")
      .update({
        quantity: 30,
        updatedByUid: BOB_UID,
        updatedByName: "Bob",
        updatedAt: now,
      })
  );
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("batches")
      .doc("batch_locked")
      .delete()
  );

  // Immutable countHistory creation MUST fail while session is LOCKED
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_locked")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        sku: "LBL-400",
        itemName: "Thermal Labels",
        uom: "rolls",
        erpClosingBalance: 40,
        physicalCountQty: 40,
        goodCountQty: 40,
        damagedCountQty: 0,
        sessionId: "sess_locked",
        sessionTitle: "Locked Audit",
        variance: 0,
        status: "MATCH",
        warehouseBreakdown: [],
        locationBreakdown: [],
        batchBreakdown: [],
        countedByUid: BOB_UID,
        countedByName: "Bob",
        notes: "",
        countedAt: now,
      })
  );

  // Action B (Warehouse reassignment) MUST still succeed while session is LOCKED
  await assertSucceeds(
    itemRef.update({
      warehouseId: "wh_cold",
      warehouseName: "Cold Storage",
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );
});

test("Good vs Damaged Split: allows exact 3-decimal split (good + damaged == total) and null reset; rejects mismatched totals", async () => {
  await seedWorkspaceAndItem();
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const itemRef = aliceDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1");

  // Valid 3-decimal split on item Action A
  await assertSucceeds(
    itemRef.update({
      physicalCountQty: 39.875,
      goodCountQty: 35.625,
      damagedCountQty: 4.25,
      countSessionId: "sess_1",
      countSessionTitle: "Nov 2026 Full Stocktake",
      packageSummary: "",
      locationCounts: [],
      countedByUid: ALICE_UID,
      countedByName: "Alice",
      lastCountedAt: now,
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: now,
    })
  );

  // Valid Good + Damaged split on immutable countHistory
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_split_ok")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        sku: "LBL-400",
        itemName: "Thermal Labels",
        uom: "rolls",
        erpClosingBalance: 40,
        physicalCountQty: 39.875,
        goodCountQty: 35.625,
        damagedCountQty: 4.25,
        sessionId: "sess_1",
        sessionTitle: "Nov 2026 Full Stocktake",
        variance: -0.125,
        status: "SHORT",
        packageSummary: "",
        warehouseBreakdown: [],
        locationBreakdown: [],
        batchBreakdown: [],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        notes: "Quarantined damaged cartons",
        countedAt: now,
      })
  );

  // Mismatched split on item MUST fail (30 + 5 != 40)
  await assertFails(
    itemRef.update({
      physicalCountQty: 40,
      goodCountQty: 30,
      damagedCountQty: 5,
      countedByUid: ALICE_UID,
      countedByName: "Alice",
      lastCountedAt: now,
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: now,
    })
  );

  // Mismatched split on countHistory MUST fail (30 + 5 != 40)
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("countHistory")
      .doc("hist_split_bad")
      .set({
        workspaceId: "ws_alice",
        itemId: "item_1",
        sku: "LBL-400",
        itemName: "Thermal Labels",
        uom: "rolls",
        erpClosingBalance: 40,
        physicalCountQty: 40,
        goodCountQty: 30,
        damagedCountQty: 5,
        variance: 0,
        status: "MATCH",
        warehouseBreakdown: [],
        locationBreakdown: [],
        batchBreakdown: [],
        countedByUid: ALICE_UID,
        countedByName: "Alice",
        notes: "Invalid split",
        countedAt: now,
      })
  );

  // Session reset back to Pending (null physicalCountQty, goodCountQty, damagedCountQty) succeeds when ACTIVE
  await assertSucceeds(
    itemRef.update({
      physicalCountQty: null,
      goodCountQty: null,
      damagedCountQty: null,
      countSessionId: "sess_2",
      countSessionTitle: "Dec 2026 Cycle Count",
      packageSummary: "",
      locationCounts: [],
      countedByUid: "",
      countedByName: "",
      lastCountedAt: null,
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: now,
    })
  );
});

test("ABC Cycle Count Priority: supervisor/owner can set abcClass A/B/C (even when session locked) and scope sessions by ABC; invalid class or non-owner rejected", async () => {
  await seedWorkspaceAndItem();
  const now = new Date(Date.now() - 1000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      activeSessionId: "sess_locked",
      activeSessionTitle: "Locked Audit",
      activeSessionStatus: "LOCKED",
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceItemRef = aliceDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1");
  const bobItemRef = bobDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1");

  // Supervisor (owner) CAN assign abcClass A even while session is LOCKED
  await assertSucceeds(
    aliceItemRef.update({
      abcClass: "A",
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: now,
    })
  );

  // Non-owner member CANNOT assign abcClass
  await assertFails(
    bobItemRef.update({
      abcClass: "C",
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );

  // Invalid abcClass value MUST fail
  await assertFails(
    aliceItemRef.update({
      abcClass: "Z",
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: now,
    })
  );

  // Owner cannot tamper with inStockQty alongside abcClass
  await assertFails(
    aliceItemRef.update({
      abcClass: "B",
      inStockQty: 999,
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: now,
    })
  );

  // Supervisor can create a Class A Weekly Audit count session and set activeSessionScopeAbcClass
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").collection("countSessions").doc("sess_abc_a").set({
      workspaceId: "ws_alice",
      title: "Class A Weekly Audit",
      status: "ACTIVE",
      scopeWarehouseId: "",
      scopeWarehouseName: "",
      scopeCategory: "",
      scopeAbcClass: "A",
      totalTargetSkus: 1,
      startedByUid: ALICE_UID,
      startedByName: "Alice",
      lockedByUid: "",
      lockedByName: "",
      startedAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      activeSessionId: "sess_abc_a",
      activeSessionTitle: "Class A Weekly Audit",
      activeSessionStatus: "ACTIVE",
      activeSessionScopeWarehouseId: "",
      activeSessionScopeWarehouseName: "",
      activeSessionScopeCategory: "",
      activeSessionScopeAbcClass: "A",
      activeSessionStartedAt: now,
      activeSessionLockedAt: null,
      updatedAt: now,
    })
  );
});

test("Team Directory, Member Blocking & Module Permissions: Admin controls access while blocked members are denied subcollections", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Admin can create a new workspace with memberNames, blockedMemberUids, and teamAllowedModules
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_dir").set({
      name: "Dir Warehouse",
      ownerId: ALICE_UID,
      joinCode: "DIR123",
      memberUids: [ALICE_UID],
      memberNames: { [ALICE_UID]: "Alice Admin" },
      blockedMemberUids: [],
      teamAllowedModules: ["STOCK_COUNT", "BATCHES", "TEAM_CHAT"],
      memberCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob CANNOT spoof Alice's name on join
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      [`memberNames.${ALICE_UID}`]: "Fake Alice",
      updatedAt: now,
    })
  );

  // Bob joins with his own display name in memberNames
  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      [`memberNames.${BOB_UID}`]: "Bob Worker",
      updatedAt: now,
    })
  );

  // Bob can sync his own display name, but cannot touch Alice's entry
  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").update({
      [`memberNames.${BOB_UID}`]: "Bob Lead Counter",
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").update({
      [`memberNames.${ALICE_UID}`]: "Hijacked",
      updatedAt: now,
    })
  );

  // Non-owner CANNOT update teamAllowedModules or block anyone
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").update({
      teamAllowedModules: ["STOCK_COUNT", "INVENTORY"],
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").update({
      blockedMemberUids: [ALICE_UID],
      updatedAt: now,
    })
  );

  // Owner CANNOT add herself to blockedMemberUids or write invalid module names
  await assertFails(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      blockedMemberUids: [ALICE_UID],
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      teamAllowedModules: ["DASHBOARD"],
      updatedAt: now,
    })
  );

  // Owner CAN update teamAllowedModules cleanly
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      teamAllowedModules: ["STOCK_COUNT", "BATCHES", "TEAM_CHAT", "INVENTORY"],
      updatedAt: now,
    })
  );

  // Owner blocks Bob
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      blockedMemberUids: [BOB_UID],
      updatedAt: now,
    })
  );

  // Blocked Bob can STILL read workspace header (so UI shows Blocked screen cleanly)
  await assertSucceeds(bobDb.collection("workspaces").doc("ws_alice").get());

  // Blocked Bob is DENIED all workspace subcollection reads & writes
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").collection("items").get()
  );
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1").update({
      physicalCountQty: 42,
      goodCountQty: 42,
      damagedCountQty: 0,
      countedByUid: BOB_UID,
      countedByName: "Bob",
      lastCountedAt: now,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").collection("warehouses").get()
  );
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").collection("batches").get()
  );
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").collection("messages").get()
  );
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").update({
      [`memberNames.${BOB_UID}`]: "Bob Trying Write",
      updatedAt: now,
    })
  );

  // Owner CAN still access everything and unblock Bob
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").collection("items").get()
  );
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      blockedMemberUids: [],
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").collection("items").get()
  );

  // Owner CAN remove Bob from workspace while keeping him in blockedMemberUids
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID],
      memberCount: 1,
      blockedMemberUids: [BOB_UID],
      memberNames: {},
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("workspaces").doc("ws_alice").get());
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").collection("items").get()
  );

  // Removed & blocked Bob CANNOT rejoin with the same invite code
  await assertFails(
    bobDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      [`memberNames.${BOB_UID}`]: "Bob Worker",
      updatedAt: now,
    })
  );

  // Owner explicitly unblocks Bob -> Bob can now rejoin with invite code
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      blockedMemberUids: [],
      updatedAt: now,
    })
  );

  // Blocked member CAN still leave voluntarily if they haven't been removed yet
  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      [`memberNames.${BOB_UID}`]: "Bob Worker",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_alice").update({
      blockedMemberUids: [BOB_UID],
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID],
      memberCount: 1,
      memberNames: {},
      updatedAt: now,
    })
  );
});

test("Enterprise Audit Controls: varianceTolerancePct bounds, varianceReason & recountRequired fields, and Maker-Checker verification", async () => {
  await seedWorkspaceAndItem();
  const now = new Date(Date.now() - 1000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const wsAliceRef = aliceDb.collection("workspaces").doc("ws_alice");
  const wsBobRef = bobDb.collection("workspaces").doc("ws_alice");
  const bobItemRef = bobDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1");
  const aliceItemRef = aliceDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1");

  // Owner CAN update varianceTolerancePct within 0.1..100
  await assertSucceeds(wsAliceRef.update({ varianceTolerancePct: 2.5, updatedAt: now }));

  // Out-of-bounds tolerance MUST fail
  await assertFails(wsAliceRef.update({ varianceTolerancePct: 0.0, updatedAt: now }));
  await assertFails(wsAliceRef.update({ varianceTolerancePct: 150, updatedAt: now }));

  // Non-owner CANNOT update varianceTolerancePct
  await assertFails(wsBobRef.update({ varianceTolerancePct: 10, updatedAt: now }));

  // Worker (Bob) counts with varianceReason and triggers recountRequired=true
  await assertSucceeds(
    bobItemRef.update({
      physicalCountQty: 30,
      goodCountQty: 30,
      damagedCountQty: 0,
      varianceReason: "Unrecorded Issue / Usage",
      recountRequired: true,
      recountVerifiedByUid: "",
      recountVerifiedByName: "",
      recountVerifiedAt: null,
      countedByUid: BOB_UID,
      countedByName: "Bob",
      lastCountedAt: now,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );

  // Count history snapshot with varianceReason + recountRequired succeeds
  await assertSucceeds(
    bobDb.collection("workspaces").doc("ws_alice").collection("countHistory").doc("hist_recount_1").set({
      workspaceId: "ws_alice",
      itemId: "item_1",
      sku: "LBL-400",
      itemName: "Thermal Labels",
      uom: "rolls",
      erpClosingBalance: 40,
      physicalCountQty: 30,
      goodCountQty: 30,
      damagedCountQty: 0,
      variance: -10,
      status: "SHORT",
      varianceReason: "Unrecorded Issue / Usage",
      recountRequired: true,
      warehouseBreakdown: [],
      locationBreakdown: [],
      batchBreakdown: [],
      countedByUid: BOB_UID,
      countedByName: "Bob",
      notes: "25% variance flagged",
      countedAt: now,
    })
  );

  // Original non-owner worker (Bob) CANNOT verify & clear his own recountRequired flag
  await assertFails(
    bobItemRef.update({
      recountRequired: false,
      recountVerifiedByUid: BOB_UID,
      recountVerifiedByName: "Bob",
      recountVerifiedAt: now,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );

  // Supervisor (Alice) CAN verify & approve the recount to clear the flag
  await assertSucceeds(
    aliceItemRef.update({
      recountRequired: false,
      recountVerifiedByUid: ALICE_UID,
      recountVerifiedByName: "Alice",
      recountVerifiedAt: now,
      updatedByUid: ALICE_UID,
      updatedByName: "Alice",
      updatedAt: now,
    })
  );
});

test("Supervisor Roles & Reorder Level (minOrderQty): owner promotes/demotes supervisors; promoted supervisor manages sessions/minOrderQty/recounts but cannot alter roles or module lists", async () => {
  await seedWorkspaceAndItem();
  const now = new Date(Date.now() - 1000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("workspaces").doc("ws_alice").update({
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      memberCount: 3,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const wsAliceRef = aliceDb.collection("workspaces").doc("ws_alice");
  const wsBobRef = bobDb.collection("workspaces").doc("ws_alice");
  const bobItemRef = bobDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1");
  const charlieItemRef = charlieDb.collection("workspaces").doc("ws_alice").collection("items").doc("item_1");

  // Regular worker (Bob) cannot self-promote or edit minOrderQty
  await assertFails(wsBobRef.update({ supervisorUids: [BOB_UID], updatedAt: now }));
  await assertFails(
    bobItemRef.update({
      minOrderQty: 25,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );

  // Owner (Alice) promotes Bob to Supervisor
  await assertSucceeds(wsAliceRef.update({ supervisorUids: [BOB_UID], updatedAt: now }));

  // Promoted Supervisor (Bob) CANNOT edit teamAllowedModules, blockedMemberUids, name, or supervisorUids
  await assertFails(wsBobRef.update({ name: "Hijacked Depot", updatedAt: now }));
  await assertFails(wsBobRef.update({ supervisorUids: [BOB_UID, CHARLIE_UID], updatedAt: now }));
  await assertFails(wsBobRef.update({ blockedMemberUids: [CHARLIE_UID], updatedAt: now }));

  // Promoted Supervisor (Bob) CAN update blindCountMode, varianceTolerancePct, and start/lock CountSession
  await assertSucceeds(wsBobRef.update({ blindCountMode: true, varianceTolerancePct: 3.0, updatedAt: now }));
  await assertSucceeds(
    wsBobRef.collection("countSessions").doc("sess_sup_1").set({
      workspaceId: "ws_alice",
      title: "Supervisor Shift Audit",
      status: "ACTIVE",
      scopeWarehouseId: "",
      scopeWarehouseName: "",
      scopeCategory: "",
      totalTargetSkus: 1,
      startedByUid: BOB_UID,
      startedByName: "Bob",
      lockedByUid: "",
      lockedByName: "",
      startedAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    wsBobRef.update({
      activeSessionId: "sess_sup_1",
      activeSessionTitle: "Supervisor Shift Audit",
      activeSessionStatus: "ACTIVE",
      activeSessionStartedAt: now,
      activeSessionLockedAt: null,
      updatedAt: now,
    })
  );

  // Promoted Supervisor (Bob) CAN update minOrderQty & abcClass via Action C (without altering inStockQty)
  await assertSucceeds(
    bobItemRef.update({
      abcClass: "A",
      minOrderQty: 15.5,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );
  await assertFails(
    bobItemRef.update({
      minOrderQty: -5,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );

  // Regular worker (Charlie) still blocked from Action C minOrderQty updates
  await assertFails(
    charlieItemRef.update({
      minOrderQty: 10,
      updatedByUid: CHARLIE_UID,
      updatedByName: "Charlie",
      updatedAt: now,
    })
  );

  // Promoted Supervisor (Bob) CAN verify recount even on his own item
  await assertSucceeds(
    bobItemRef.update({
      physicalCountQty: 20,
      goodCountQty: 20,
      damagedCountQty: 0,
      recountRequired: true,
      recountVerifiedByUid: "",
      recountVerifiedByName: "",
      recountVerifiedAt: null,
      countedByUid: BOB_UID,
      countedByName: "Bob",
      lastCountedAt: now,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobItemRef.update({
      recountRequired: false,
      recountVerifiedByUid: BOB_UID,
      recountVerifiedByName: "Bob",
      recountVerifiedAt: now,
      updatedByUid: BOB_UID,
      updatedByName: "Bob",
      updatedAt: now,
    })
  );

  // If Alice blocks or demotes Bob, Bob loses supervisor rights immediately
  await assertSucceeds(wsAliceRef.update({ supervisorUids: [], updatedAt: now }));
  await assertFails(wsBobRef.update({ blindCountMode: false, updatedAt: now }));
});

function createFirestoreBlob(sizeBytes) {
  const compatApp = require(
    require.resolve("firebase/compat/app", {
      paths: [
        __dirname,
        "/usr/local/lib/node_modules/@firebase/rules-unit-testing/node_modules",
      ],
    })
  );
  require(
    require.resolve("firebase/compat/firestore", {
      paths: [
        __dirname,
        "/usr/local/lib/node_modules/@firebase/rules-unit-testing/node_modules",
      ],
    })
  );
  const firebaseCompat = compatApp.default || compatApp;
  const bytes = new Uint8Array(sizeBytes);
  if (sizeBytes > 0) bytes[0] = 0xff;
  if (sizeBytes > 1) bytes[1] = 0xd8;
  return firebaseCompat.firestore.Blob.fromUint8Array(bytes);
}

test("Shared Scans in Team Chat: atomic batch create, member read, blocked/non-member denial, 5-page & 900KB limits, sender delete, expired supervisor cleanup, and session lock bypass", async () => {
  await seedWorkspaceAndItem();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = adminTimestamp();
  const expireAt = new Date(now.getTime() + 30 * 24 * 60 * 60 * 1000);

  // Add Bob as member & lock the count session to confirm session lock does NOT block Team Chat scans
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("workspaces")
      .doc("ws_alice")
      .update({
        memberUids: [ALICE_UID, BOB_UID],
        activeSessionStatus: "LOCKED",
      });
  });

  const wsAliceRef = aliceDb.collection("workspaces").doc("ws_alice");
  const msgRef = wsAliceRef.collection("messages").doc("msg_scan_1");
  const page0Ref = msgRef.collection("scanPages").doc("0");
  const page1Ref = msgRef.collection("scanPages").doc("1");

  const smallBlob = createFirestoreBlob(2048);
  const sharedItems = [
    {
      itemId: "item_1",
      sku: "LBL-400",
      itemName: "Thermal Labels",
      qty: "40",
      uom: "rolls",
      warehouseName: "Main Warehouse",
      batchNumber: "LOT-2026A",
      expiryDate: "2027-01-31",
    },
  ];

  // 1. Atomic WriteBatch: message + 2 scanPages succeeds for active member (sender) even while session is LOCKED
  const createBatch = aliceDb.batch();
  createBatch.set(msgRef, {
    workspaceId: "ws_alice",
    senderUid: ALICE_UID,
    senderName: "Alice",
    text: "",
    tag: "Note",
    taggedItems: [],
    scanTitle: "Receiving Slip #402",
    scanPageCount: 2,
    attachedScanItems: sharedItems,
    expireAt,
    createdAt: now,
  });
  createBatch.set(page0Ref, {
    bytes: smallBlob,
    contentType: "image/jpeg",
    width: 960,
    height: 1280,
    expireAt,
  });
  createBatch.set(page1Ref, {
    bytes: smallBlob,
    contentType: "image/jpeg",
    width: 960,
    height: 1280,
    expireAt,
  });
  await assertSucceeds(createBatch.commit());

  // 2. Active workspace member (Bob) CAN get & list message and scanPages
  await assertSucceeds(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_1")
      .get()
  );
  await assertSucceeds(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_1")
      .collection("scanPages")
      .doc("0")
      .get()
  );
  await assertSucceeds(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_1")
      .collection("scanPages")
      .get()
  );

  // 3. Non-member (Charlie) DENIED read & write on scanPages
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_1")
      .collection("scanPages")
      .doc("0")
      .get()
  );
  await assertFails(
    charlieDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_1")
      .collection("scanPages")
      .get()
  );

  // 4. Orphan scanPage write (without parent message) and non-sender page write DENIED
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_1")
      .collection("scanPages")
      .doc("0")
      .set({
        bytes: smallBlob,
        contentType: "image/jpeg",
        width: 800,
        height: 1000,
        expireAt,
      })
  );
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_orphan")
      .collection("scanPages")
      .doc("0")
      .set({
        bytes: smallBlob,
        contentType: "image/jpeg",
        width: 800,
        height: 1000,
        expireAt,
      })
  );

  // 5. Page index beyond scanPageCount or > 5 pages DENIED
  const badPageCountBatch = aliceDb.batch();
  const msgOverRef = wsAliceRef.collection("messages").doc("msg_scan_over");
  badPageCountBatch.set(msgOverRef, {
    workspaceId: "ws_alice",
    senderUid: ALICE_UID,
    senderName: "Alice",
    text: "Too many pages",
    tag: "Note",
    taggedItems: [],
    scanTitle: "Over limit",
    scanPageCount: 6,
    attachedScanItems: [],
    expireAt,
    createdAt: now,
  });
  badPageCountBatch.set(msgOverRef.collection("scanPages").doc("5"), {
    bytes: smallBlob,
    contentType: "image/jpeg",
    width: 800,
    height: 1000,
    expireAt,
  });
  await assertFails(badPageCountBatch.commit());

  const mismatchIdxBatch = aliceDb.batch();
  const msgMismatchRef = wsAliceRef.collection("messages").doc("msg_scan_mismatch");
  mismatchIdxBatch.set(msgMismatchRef, {
    workspaceId: "ws_alice",
    senderUid: ALICE_UID,
    senderName: "Alice",
    text: "Mismatch index",
    tag: "Note",
    taggedItems: [],
    scanTitle: "Mismatch",
    scanPageCount: 1,
    attachedScanItems: [],
    expireAt,
    createdAt: now,
  });
  mismatchIdxBatch.set(msgMismatchRef.collection("scanPages").doc("1"), {
    bytes: smallBlob,
    contentType: "image/jpeg",
    width: 800,
    height: 1000,
    expireAt,
  });
  await assertFails(mismatchIdxBatch.commit());

  // 6. Page Blob over 900 KB (> 921600 bytes) DENIED
  const oversizedBlob = createFirestoreBlob(950000);
  const oversizeBatch = aliceDb.batch();
  const msgOversizeRef = wsAliceRef.collection("messages").doc("msg_scan_oversize");
  oversizeBatch.set(msgOversizeRef, {
    workspaceId: "ws_alice",
    senderUid: ALICE_UID,
    senderName: "Alice",
    text: "",
    tag: "Note",
    taggedItems: [],
    scanTitle: "Too big",
    scanPageCount: 1,
    attachedScanItems: [],
    expireAt,
    createdAt: now,
  });
  oversizeBatch.set(msgOversizeRef.collection("scanPages").doc("0"), {
    bytes: oversizedBlob,
    contentType: "image/jpeg",
    width: 1280,
    height: 1600,
    expireAt,
  });
  await assertFails(oversizeBatch.commit());

  // 7. Updates to scanPages DENIED
  await assertFails(page0Ref.update({ width: 500 }));

  // 8. Blocked member CANNOT read scanPages or create a scan message
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("workspaces")
      .doc("ws_alice")
      .update({
        blockedMemberUids: [BOB_UID],
        supervisorUids: [BOB_UID],
      });
  });
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_1")
      .collection("scanPages")
      .doc("0")
      .get()
  );
  const blockedBatch = bobDb.batch();
  const msgBlockedRef = bobDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("messages")
    .doc("msg_scan_blocked");
  blockedBatch.set(msgBlockedRef, {
    workspaceId: "ws_alice",
    senderUid: BOB_UID,
    senderName: "Bob",
    text: "Blocked send",
    tag: "Note",
    taggedItems: [],
    scanTitle: "Blocked",
    scanPageCount: 1,
    attachedScanItems: [],
    expireAt,
    createdAt: now,
  });
  blockedBatch.set(msgBlockedRef.collection("scanPages").doc("0"), {
    bytes: smallBlob,
    contentType: "image/jpeg",
    width: 800,
    height: 1000,
    expireAt,
  });
  await assertFails(blockedBatch.commit());

  // Unblock Bob (as active Supervisor) and verify he STILL cannot delete Alice's active scan,
  // while Alice CAN atomically delete her own message + pages
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("workspaces")
      .doc("ws_alice")
      .update({ blockedMemberUids: [] });
  });
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_1")
      .collection("scanPages")
      .doc("0")
      .delete()
  );

  const deleteBySenderBatch = aliceDb.batch();
  deleteBySenderBatch.delete(page0Ref);
  deleteBySenderBatch.delete(page1Ref);
  deleteBySenderBatch.delete(msgRef);
  await assertSucceeds(deleteBySenderBatch.commit());

  // 9. Expired scan cleanup: active Supervisor (Bob) CAN delete expired scan + pages in batch
  const expiredAt = new Date(now.getTime() - 60 * 60 * 1000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const expMsg = db
      .collection("workspaces")
      .doc("ws_alice")
      .collection("messages")
      .doc("msg_scan_expired");
    await expMsg.set({
      workspaceId: "ws_alice",
      senderUid: ALICE_UID,
      senderName: "Alice",
      text: "",
      tag: "Note",
      taggedItems: [],
      scanTitle: "Old Scan",
      scanPageCount: 1,
      attachedScanItems: [],
      expireAt: expiredAt,
      createdAt: expiredAt,
    });
    await expMsg.collection("scanPages").doc("0").set({
      bytes: smallBlob,
      contentType: "image/jpeg",
      width: 640,
      height: 800,
      expireAt: expiredAt,
    });
  });

  const bobExpMsgRef = bobDb
    .collection("workspaces")
    .doc("ws_alice")
    .collection("messages")
    .doc("msg_scan_expired");
  const cleanupBatch = bobDb.batch();
  cleanupBatch.delete(bobExpMsgRef.collection("scanPages").doc("0"));
  cleanupBatch.delete(bobExpMsgRef);
  await assertSucceeds(cleanupBatch.commit());
});



