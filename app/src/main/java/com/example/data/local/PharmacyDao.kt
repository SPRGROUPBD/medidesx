package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PharmacyDao {
    // Users
    @Query("SELECT * FROM users ORDER BY id ASC")
    fun observeUsers(): Flow<List<UserAccount>>

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun getUserByUsername(username: String): UserAccount?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getUserById(id: Long): UserAccount?

    @Query("SELECT COUNT(*) FROM users")
    suspend fun countUsers(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UserAccount): Long

    @Update
    suspend fun updateUser(user: UserAccount)

    // Medicines
    @Query("SELECT * FROM medicines ORDER BY brandName ASC")
    fun observeMedicines(): Flow<List<Medicine>>

    @Query("SELECT * FROM medicines ORDER BY brandName ASC")
    suspend fun getAllMedicinesOnce(): List<Medicine>

    @Query("SELECT * FROM medicines WHERE id = :id LIMIT 1")
    suspend fun getMedicineById(id: Long): Medicine?

    @Query("SELECT * FROM medicines WHERE barcode = :barcode LIMIT 1")
    suspend fun getMedicineByBarcode(barcode: String): Medicine?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedicine(medicine: Medicine): Long

    @Update
    suspend fun updateMedicine(medicine: Medicine)

    @Query("DELETE FROM medicines WHERE id = :id")
    suspend fun deleteMedicineById(id: Long)

    // Batches
    @Query("SELECT * FROM batches ORDER BY expiryDate ASC")
    fun observeBatches(): Flow<List<MedicineBatch>>

    @Query("SELECT * FROM batches ORDER BY expiryDate ASC")
    suspend fun getAllBatchesOnce(): List<MedicineBatch>

    @Query("SELECT * FROM batches WHERE id = :id LIMIT 1")
    suspend fun getBatchById(id: Long): MedicineBatch?

    @Query("SELECT * FROM batches WHERE medicineId = :medicineId ORDER BY expiryDate ASC")
    suspend fun getBatchesForMedicine(medicineId: Long): List<MedicineBatch>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(batch: MedicineBatch): Long

    @Update
    suspend fun updateBatch(batch: MedicineBatch)

    @Query("UPDATE batches SET availableQty = :newQty WHERE id = :batchId")
    suspend fun updateBatchQty(batchId: Long, newQty: Int)

    @Query("UPDATE batches SET availableQty = :newPacks, loosePieces = :newLoose WHERE id = :batchId")
    suspend fun updateBatchStock(batchId: Long, newPacks: Int, newLoose: Int)

    // Customers
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun observeCustomers(): Flow<List<Customer>>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomersOnce(): List<Customer>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerById(id: Long): Customer?

    @Query("SELECT * FROM customers WHERE lower(trim(name)) = lower(trim(:name)) LIMIT 1")
    suspend fun findCustomerByName(name: String): Customer?

    @Query("SELECT * FROM customers WHERE trim(phone) != '' AND trim(phone) = trim(:phone) LIMIT 1")
    suspend fun findCustomerByPhone(phone: String): Customer?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: Customer): Long

    @Update
    suspend fun updateCustomer(customer: Customer)

    // Suppliers
    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    fun observeSuppliers(): Flow<List<Supplier>>

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    suspend fun getAllSuppliersOnce(): List<Supplier>

    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1")
    suspend fun getSupplierById(id: Long): Supplier?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplier(supplier: Supplier): Long

    @Update
    suspend fun updateSupplier(supplier: Supplier)

    // Sales
    @Query("SELECT * FROM sales ORDER BY saleDate DESC")
    fun observeSales(): Flow<List<Sale>>

    @Query("SELECT * FROM sales ORDER BY saleDate DESC")
    suspend fun getAllSalesOnce(): List<Sale>

    @Query("SELECT * FROM sales WHERE id = :id LIMIT 1")
    suspend fun getSaleById(id: Long): Sale?

    @Query("SELECT * FROM sales WHERE clientRequestId = :reqId LIMIT 1")
    suspend fun getSaleByRequestId(reqId: String): Sale?

    @Query("SELECT COUNT(*) FROM sales")
    suspend fun countSales(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSale(sale: Sale): Long

    @Update
    suspend fun updateSale(sale: Sale)

    // Sale Items
    @Query("SELECT * FROM sale_items")
    fun observeAllSaleItems(): Flow<List<SaleItem>>

    @Query("SELECT * FROM sale_items")
    suspend fun getAllSaleItemsOnce(): List<SaleItem>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    suspend fun getSaleItems(saleId: Long): List<SaleItem>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSaleItem(item: SaleItem): Long

    @Update
    suspend fun updateSaleItem(item: SaleItem)

    // Purchases
    @Query("SELECT * FROM purchases ORDER BY purchaseDate DESC")
    fun observePurchases(): Flow<List<Purchase>>

    @Query("SELECT * FROM purchases ORDER BY purchaseDate DESC")
    suspend fun getAllPurchasesOnce(): List<Purchase>

    @Query("SELECT COUNT(*) FROM purchases")
    suspend fun countPurchases(): Int

    @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1")
    suspend fun getPurchaseById(id: Long): Purchase?

    @Query("SELECT * FROM purchases WHERE lower(trim(invoiceNo)) = lower(trim(:invoiceNo)) LIMIT 1")
    suspend fun getPurchaseByInvoiceNo(invoiceNo: String): Purchase?

    @Query("SELECT * FROM purchases WHERE clientRequestId = :reqId LIMIT 1")
    suspend fun getPurchaseByRequestId(reqId: String): Purchase?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPurchase(purchase: Purchase): Long

    @Update
    suspend fun updatePurchase(purchase: Purchase)

    @Query("SELECT * FROM purchase_items")
    fun observeAllPurchaseItems(): Flow<List<PurchaseItem>>

    @Query("SELECT * FROM purchase_items")
    suspend fun getAllPurchaseItemsOnce(): List<PurchaseItem>

    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun getPurchaseItems(purchaseId: Long): List<PurchaseItem>

    @Query("DELETE FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun deletePurchaseItemsForPurchase(purchaseId: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPurchaseItem(item: PurchaseItem): Long

    @Update
    suspend fun updatePurchaseItem(item: PurchaseItem)

    // Purchase Returns
    @Query("SELECT * FROM purchase_returns ORDER BY returnDate DESC")
    fun observePurchaseReturns(): Flow<List<PurchaseReturn>>

    @Query("SELECT * FROM purchase_returns ORDER BY returnDate DESC")
    suspend fun getAllPurchaseReturnsOnce(): List<PurchaseReturn>

    @Query("SELECT COUNT(*) FROM purchase_returns")
    suspend fun countPurchaseReturns(): Int

    @Query("SELECT * FROM purchase_returns WHERE lower(trim(returnInvoiceNo)) = lower(trim(:returnInvoiceNo)) LIMIT 1")
    suspend fun getPurchaseReturnByInvoiceNo(returnInvoiceNo: String): PurchaseReturn?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPurchaseReturn(ret: PurchaseReturn): Long

    @Query("SELECT * FROM purchase_return_items")
    fun observeAllPurchaseReturnItems(): Flow<List<PurchaseReturnItem>>

    @Query("SELECT * FROM purchase_return_items")
    suspend fun getAllPurchaseReturnItemsOnce(): List<PurchaseReturnItem>

    @Query("SELECT * FROM purchase_return_items WHERE returnId = :returnId")
    suspend fun getPurchaseReturnItems(returnId: Long): List<PurchaseReturnItem>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPurchaseReturnItem(item: PurchaseReturnItem): Long

    // Purchase Audit Logs
    @Query("SELECT * FROM purchase_audit_logs ORDER BY createdAt DESC LIMIT 300")
    fun observePurchaseAuditLogs(): Flow<List<PurchaseAuditLog>>

    @Query("SELECT * FROM purchase_audit_logs ORDER BY createdAt DESC")
    suspend fun getAllPurchaseAuditLogsOnce(): List<PurchaseAuditLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseAuditLog(log: PurchaseAuditLog): Long

    // Expenses
    @Query("SELECT * FROM expenses ORDER BY expenseDate DESC")
    fun observeExpenses(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses ORDER BY expenseDate DESC")
    suspend fun getAllExpensesOnce(): List<Expense>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: Expense): Long

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteExpenseById(id: Long)

    // Payments
    @Query("SELECT * FROM payments ORDER BY paymentDate DESC")
    fun observePayments(): Flow<List<PaymentRecord>>

    @Query("SELECT * FROM payments ORDER BY paymentDate DESC")
    suspend fun getAllPaymentsOnce(): List<PaymentRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: PaymentRecord): Long

    // Stock Ledger
    @Query("SELECT * FROM stock_ledger ORDER BY timestamp DESC")
    fun observeStockLedger(): Flow<List<StockLedgerEntry>>

    @Query("SELECT * FROM stock_ledger ORDER BY timestamp DESC")
    suspend fun getAllLedgerOnce(): List<StockLedgerEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockLedger(entry: StockLedgerEntry): Long

    // Audit Logs
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeAuditLogs(): Flow<List<AuditLog>>

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC")
    suspend fun getAllAuditLogsOnce(): List<AuditLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: AuditLog): Long

    // Clear tables for JSON restore
    @Query("DELETE FROM audit_logs")
    suspend fun clearAuditLogs()
    @Query("DELETE FROM stock_ledger")
    suspend fun clearStockLedger()
    @Query("DELETE FROM payments")
    suspend fun clearPayments()
    @Query("DELETE FROM expenses")
    suspend fun clearExpenses()
    @Query("DELETE FROM purchase_items")
    suspend fun clearPurchaseItems()
    @Query("DELETE FROM purchases")
    suspend fun clearPurchases()
    @Query("DELETE FROM sale_items")
    suspend fun clearSaleItems()
    @Query("DELETE FROM sales")
    suspend fun clearSales()
    @Query("DELETE FROM batches")
    suspend fun clearBatches()
    @Query("DELETE FROM medicines")
    suspend fun clearMedicines()
    @Query("DELETE FROM customers")
    suspend fun clearCustomers()
    @Query("DELETE FROM suppliers")
    suspend fun clearSuppliers()
    @Query("DELETE FROM users")
    suspend fun clearUsers()
    @Query("SELECT * FROM users ORDER BY id ASC")
    suspend fun getAllUsersOnce(): List<UserAccount>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsersReplace(items: List<UserAccount>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedicinesReplace(items: List<Medicine>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatchesReplace(items: List<MedicineBatch>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomersReplace(items: List<Customer>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuppliersReplace(items: List<Supplier>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSalesReplace(items: List<Sale>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSaleItemsReplace(items: List<SaleItem>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchasesReplace(items: List<Purchase>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseItemsReplace(items: List<PurchaseItem>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpensesReplace(items: List<Expense>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPaymentsReplace(items: List<PaymentRecord>)
    @Query("DELETE FROM purchase_return_items")
    suspend fun clearPurchaseReturnItems()
    @Query("DELETE FROM purchase_returns")
    suspend fun clearPurchaseReturns()
    @Query("DELETE FROM purchase_audit_logs")
    suspend fun clearPurchaseAuditLogs()
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseReturnsReplace(items: List<PurchaseReturn>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseReturnItemsReplace(items: List<PurchaseReturnItem>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseAuditLogsReplace(items: List<PurchaseAuditLog>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockLedgerReplace(items: List<StockLedgerEntry>)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLogsReplace(items: List<AuditLog>)
}
