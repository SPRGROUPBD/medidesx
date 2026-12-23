package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "users",
    indices = [Index(value = ["username"], unique = true)]
)
data class UserAccount(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val username: String,
    val displayName: String,
    val email: String = "",
    val role: String, // SUPER_ADMIN, MANAGER, PHARMACIST, SALES_STAFF
    val passwordHash: String,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "medicines",
    indices = [Index(value = ["barcode"]), Index(value = ["brandName"]), Index(value = ["genericName"])]
)
data class Medicine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val brandName: String,
    val genericName: String,
    val manufacturer: String,
    val category: String,
    val dosageForm: String = "Tablet",
    val strength: String = "",
    val barcode: String = "",
    val unitLabel: String = "Strip",
    val minStockAlert: Int = 15,
    val vatPercent: Double = 0.0,
    val rackNo: String = "",
    val boxPacking: String = "",
    val unitsPerBox: Int = 10,
    val stripPacking: String = "",
    val fixedSaleRate: Double = 0.0,
    val status: String = "ACTIVE", // ACTIVE, INACTIVE
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "batches",
    indices = [Index(value = ["medicineId"]), Index(value = ["expiryDate"])]
)
data class MedicineBatch(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long,
    val batchNo: String,
    val mfgDate: String, // YYYY-MM-DD
    val expiryDate: String, // YYYY-MM-DD
    val purchasePrice: Double,
    val sellingPrice: Double,
    val wholesalePrice: Double,
    val availableQty: Int,
    val loosePieces: Int = 0,
    val initialQty: Int,
    val supplierId: Long? = null,
    val mrp: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis()
)

val DOSAGE_FORMS = listOf("Tablet", "Capsule", "Syrup", "PFS", "Suspension", "Pot", "Vial")

fun defaultUnitForDosageForm(form: String): String = when (form.lowercase()) {
    "tablet", "capsule" -> "Strip (10)"
    "syrup", "suspension" -> "Bottle"
    "pfs" -> "PFS"
    "pot" -> "Pot"
    "vial" -> "Vial"
    else -> "Unit"
}

fun parsePcsPerPack(unitLabel: String): Int {
    val inParens = Regex("\\((\\d+)\\)").find(unitLabel)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (inParens != null && inParens > 0) return inParens
    val lower = unitLabel.lowercase()
    return when {
        lower.contains("strip") || lower.contains("sheet") || lower.contains("box") -> 10
        lower.contains("bottle") || lower.contains("pfs") || lower.contains("pot") ||
            lower.contains("vial") || lower.contains("syrup") || lower.contains("suspension") -> 1
        else -> 1
    }
}

fun parseStripSize(stripPacking: String): Int {
    val num = Regex("(\\d+)").find(stripPacking)?.groupValues?.getOrNull(1)?.toIntOrNull()
    return if (num != null && num > 0) num else 0
}

fun Medicine.effectiveUnitsPerBox(): Int =
    if (unitsPerBox > 0) unitsPerBox else parsePcsPerPack(unitLabel).coerceAtLeast(1)

fun Medicine.effectiveFixedUnitRate(fallbackBatchPrice: Double = 0.0): Double {
    if (fixedSaleRate > 0.0) return fixedSaleRate
    val upb = effectiveUnitsPerBox()
    return if (fallbackBatchPrice > 0.0) fallbackBatchPrice / upb else 0.0
}

fun MedicineBatch.totalPieces(pcsPerPack: Int): Int =
    availableQty * pcsPerPack.coerceAtLeast(1) + loosePieces

fun formatStockSummary(packs: Int, loose: Int, pcsPerPack: Int): String {
    return if (pcsPerPack <= 1 || loose == 0) {
        packs.toString()
    } else {
        "${packs}b + ${loose}u"
    }
}

fun saleUnitMultiplier(saleUnit: String, isPieceMode: Boolean, unitsPerBox: Int, stripPacking: String): Int =
    when (saleUnit.uppercase()) {
        "UNIT" -> 1
        "STRIP" -> parseStripSize(stripPacking).takeIf { it > 0 } ?: 10.coerceAtMost(unitsPerBox.coerceAtLeast(1))
        "BOX" -> unitsPerBox.coerceAtLeast(1)
        else -> if (isPieceMode) 1 else unitsPerBox.coerceAtLeast(1)
    }

@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val dueBalance: Double = 0.0,
    val totalPurchased: Double = 0.0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "suppliers")
data class Supplier(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val company: String = "",
    val phone: String = "",
    val address: String = "",
    val payableBalance: Double = 0.0,
    val totalSupplied: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sales",
    indices = [Index(value = ["invoiceNo"], unique = true), Index(value = ["clientRequestId"], unique = true)]
)
data class Sale(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNo: String,
    val clientRequestId: String,
    val customerId: Long? = null,
    val customerName: String = "Walk-in Customer",
    val subtotal: Double,
    val discountAmount: Double,
    val vatAmount: Double,
    val netTotal: Double,
    val cashPaid: Double,
    val bkashPaid: Double,
    val nagadPaid: Double,
    val dueAmount: Double,
    val changeAmount: Double = 0.0,
    val totalCost: Double,
    val grossProfit: Double,
    val status: String = "COMPLETED", // COMPLETED, PARTIAL_RETURN, RETURNED
    val createdBy: String,
    val note: String = "",
    val saleDate: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sale_items",
    indices = [Index(value = ["saleId"]), Index(value = ["batchId"])]
)
data class SaleItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val medicineId: Long,
    val batchId: Long,
    val medicineName: String,
    val batchNo: String,
    val expiryDate: String,
    val qty: Int,
    val returnedQty: Int = 0,
    val unitPrice: Double,
    val unitCost: Double,
    val lineTotal: Double,
    val lineProfit: Double,
    val isPieceMode: Boolean = false,
    val pcsPerPack: Int = 1,
    val doseNote: String = "",
    val saleUnit: String = "", // UNIT, STRIP, BOX
    val rateMode: String = "BATCH" // FIXED, BATCH
)

@Entity(
    tableName = "purchases",
    indices = [Index(value = ["invoiceNo"], unique = true), Index(value = ["clientRequestId"], unique = true)]
)
data class Purchase(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNo: String,
    val supplierId: Long,
    val supplierName: String,
    val totalAmount: Double,
    val paidAmount: Double,
    val dueAmount: Double,
    val paymentMethod: String = "CASH",
    val note: String = "",
    val discountAmount: Double = 0.0,
    val status: String = "COMPLETED", // COMPLETED, PARTIAL_RETURN, RETURNED, CANCELLED
    val createdBy: String,
    val purchaseDate: Long = System.currentTimeMillis(),
    val clientRequestId: String = "",
    val totalQuantity: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedBy: String = ""
)

@Entity(
    tableName = "purchase_items",
    indices = [Index(value = ["purchaseId"])]
)
data class PurchaseItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: Long,
    val medicineId: Long,
    val medicineName: String,
    val batchNo: String,
    val mfgDate: String,
    val expiryDate: String,
    val qty: Int, // smallest selling units when unitsPerBox == 1, or boxes otherwise
    val purchasePrice: Double,
    val sellingPrice: Double,
    val wholesalePrice: Double,
    val lineTotal: Double,
    val unitsPerBox: Int = 1,
    val mrp: Double = 0.0,
    val returnedQty: Int = 0,
    val batchId: Long = 0L,
    val purchaseRatePerUnit: Double = 0.0,
    val salePricePerUnit: Double = 0.0
)

@Entity(
    tableName = "purchase_returns",
    indices = [Index(value = ["originalPurchaseId"]), Index(value = ["returnInvoiceNo"], unique = true)]
)
data class PurchaseReturn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalPurchaseId: Long,
    val originalInvoiceNo: String,
    val returnInvoiceNo: String,
    val returnDate: Long = System.currentTimeMillis(),
    val returnAmount: Double,
    val totalQty: Int,
    val reason: String = "",
    val status: String = "COMPLETED", // COMPLETED, CANCELLED
    val createdAt: Long = System.currentTimeMillis(),
    val createdBy: String
)

@Entity(
    tableName = "purchase_return_items",
    indices = [Index(value = ["returnId"]), Index(value = ["medicineId"]), Index(value = ["batchId"])]
)
data class PurchaseReturnItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val returnId: Long,
    val purchaseItemId: Long,
    val medicineId: Long,
    val medicineName: String,
    val batchId: Long,
    val batchNo: String,
    val quantity: Int,
    val returnRate: Double,
    val lineTotal: Double
)

@Entity(
    tableName = "purchase_audit_logs",
    indices = [Index(value = ["purchaseId"])]
)
data class PurchaseAuditLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: Long,
    val invoiceNo: String,
    val action: String, // CREATE, EDIT, RETURN, CANCEL
    val oldData: String = "",
    val newData: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val createdBy: String
)

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String,
    val amount: Double,
    val paymentMethod: String = "CASH",
    val notes: String = "",
    val createdBy: String,
    val expenseDate: Long = System.currentTimeMillis()
)

@Entity(tableName = "payments")
data class PaymentRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val direction: String, // IN, OUT
    val partyType: String, // SALE, CUSTOMER, SUPPLIER, PURCHASE, EXPENSE, REFUND
    val partyId: Long? = null,
    val partyName: String,
    val refNo: String = "",
    val amount: Double,
    val method: String, // CASH, BKASH, NAGAD, BANK
    val note: String = "",
    val createdBy: String,
    val paymentDate: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stock_ledger",
    indices = [Index(value = ["medicineId"]), Index(value = ["batchId"])]
)
data class StockLedgerEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long,
    val medicineName: String,
    val batchId: Long,
    val batchNo: String,
    val changeType: String, // OPENING, PURCHASE, PURCHASE_EDIT_REVERSE, PURCHASE_EDIT_APPLY, PURCHASE_RETURN, PURCHASE_CANCEL, SALE, RETURN, ADJUSTMENT
    val qtyChange: Int,
    val balanceAfter: Int,
    val refNo: String = "",
    val reason: String = "",
    val createdBy: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actorName: String,
    val actorRole: String,
    val action: String,
    val entityType: String,
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)
