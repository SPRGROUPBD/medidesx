package com.example.util

import java.security.MessageDigest

enum class UserRole(val labelEn: String, val labelBn: String) {
    SUPER_ADMIN("Super Admin", "সুপার অ্যাডমিন"),
    MANAGER("Manager", "ম্যানেজার"),
    PHARMACIST("Pharmacist", "ফার্মাসিস্ট"),
    SALES_STAFF("Sales Staff", "সেলস স্টাফ");

    val canAccessPos: Boolean
        get() = true

    val canProcessReturn: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER

    val canManageMedicines: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER || this == PHARMACIST

    val canAdjustStock: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER || this == PHARMACIST

    val canAllowNegativeStock: Boolean
        get() = this == SUPER_ADMIN

    val canManagePurchases: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER || this == PHARMACIST

    val canAccessAccounts: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER

    val canManageExpenses: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER

    val canManageParties: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER || this == SALES_STAFF

    val canManageUsers: Boolean
        get() = this == SUPER_ADMIN

    val canBackupRestore: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER

    val canViewAuditLogs: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER

    val canEditSettings: Boolean
        get() = this == SUPER_ADMIN || this == MANAGER

    companion object {
        fun fromNameSafe(name: String): UserRole =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SALES_STAFF
    }
}

object SecurityHash {
    fun hashPassword(raw: String, salt: String = "medidesk_v1"): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$raw".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
