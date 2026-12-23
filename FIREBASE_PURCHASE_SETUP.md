# MediDesk Purchase Management — Firebase RTDB Setup

## Database URL
`https://chat-881cc-default-rtdb.europe-west1.firebasedatabase.app`

## Why Sync Currently Returns HTTP 401 (Permission Denied)
Live testing confirmed `/medidesk/syncMeta.json` returns `HTTP 401 Permission denied`. Publish the rules in `firebase-rules.json` from Firebase Console:

1. Open **Firebase Console** → Project **chat-881cc** → **Realtime Database** → **Rules**.
2. Paste the contents of `/firebase-rules.json`.
3. Click **Publish**.

> **Production Security Note:** The default rules above allow the current MediDesk Android/Desktop apps (which use Room/SQLite staff accounts rather than Firebase Auth) to sync immediately. When you enable Firebase Authentication on Android & Web, replace `.read: true` / `.write: true` with `auth != null` and role checks against `users/{uid}/role`:
>
> ```json
> ".read": "auth != null",
> ".write": "auth != null && (root.child('users/' + auth.uid + '/role').val() == 'SUPER_ADMIN' || root.child('users/' + auth.uid + '/role').val() == 'MANAGER')"
> ```

## Synced Node Structure
MediDesk syncs its primary dataset under `/medidesk` **and** mirrors structured purchase records under `/pharmacy`:

- `/pharmacy/purchases` — Header records (`invoiceNo`, `clientRequestId`, `supplierId`, `totalAmount`, `totalQuantity`, `status`, `updatedAt`, `updatedBy`)
- `/pharmacy/purchase_items` — Line items in smallest selling units (`batchId`, `purchaseRatePerUnit`, `salePricePerUnit`, `returnedQty`)
- `/pharmacy/medicine_batches` — Batch stock records (same `medicineId` + `batchNo` + `expiryDate` updates existing batch; otherwise inserts new batch)
- `/pharmacy/purchase_returns` — Return headers (`originalPurchaseId`, `returnInvoiceNo`, `returnAmount`, `totalQty`, `reason`)
- `/pharmacy/purchase_return_items` — Per-batch returned quantities and rates
- `/pharmacy/stock_ledger` — Immutable ledger entries (`PURCHASE`, `PURCHASE_EDIT_REVERSE`, `PURCHASE_EDIT_APPLY`, `PURCHASE_RETURN`, `PURCHASE_CANCEL`)
- `/pharmacy/purchase_audit_logs` — Audit trail with `oldData` and `newData` JSON snapshots for `CREATE`, `EDIT`, `RETURN`, and `CANCEL`

## Core Rules Enforced in App
- **Smallest Selling Unit:** All purchase quantities and rates are recorded per smallest selling unit (e.g., tablet/capsule/bottle/vial).
- **No Permanent Deletes:** Historical invoices are preserved with `CANCELLED`, `PARTIAL_RETURN`, or `RETURNED` status.
- **Safe Edit/Cancel/Return:** Reversals and returns fail safely if batch stock has already been sold past the reversal quantity.
- **Platform Note:** This workspace contains the **Android (Kotlin/Compose)** and **Windows Desktop (WPF/.NET 8)** applications. A React PC web app is not included in this repository, though the mirrored `/pharmacy` RTDB schema is ready for one to connect directly.
