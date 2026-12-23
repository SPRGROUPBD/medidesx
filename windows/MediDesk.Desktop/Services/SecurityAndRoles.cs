using System.Security.Cryptography;
using System.Text;

namespace MediDesk.Desktop.Services;

public enum UserRole
{
    SUPER_ADMIN,
    MANAGER,
    PHARMACIST,
    SALES_STAFF
}

public static class RolePermissions
{
    public static UserRole Parse(string? roleName)
    {
        if (Enum.TryParse<UserRole>(roleName, true, out var r)) return r;
        return UserRole.SALES_STAFF;
    }

    public static string Label(UserRole role, bool isBn) => role switch
    {
        UserRole.SUPER_ADMIN => isBn ? "সুপার অ্যাডমিন" : "Super Admin",
        UserRole.MANAGER => isBn ? "ম্যানেজার" : "Manager",
        UserRole.PHARMACIST => isBn ? "ফার্মাসিস্ট" : "Pharmacist",
        _ => isBn ? "সেলস স্টাফ" : "Sales Staff"
    };

    public static bool CanProcessReturn(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER;
    public static bool CanManageMedicines(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER or UserRole.PHARMACIST;
    public static bool CanAdjustStock(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER or UserRole.PHARMACIST;
    public static bool CanAllowNegativeStock(UserRole r) => r is UserRole.SUPER_ADMIN;
    public static bool CanManagePurchases(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER or UserRole.PHARMACIST;
    public static bool CanAccessAccounts(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER;
    public static bool CanManageExpenses(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER;
    public static bool CanManageParties(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER or UserRole.SALES_STAFF;
    public static bool CanManageUsers(UserRole r) => r is UserRole.SUPER_ADMIN;
    public static bool CanBackupRestore(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER;
    public static bool CanViewAuditLogs(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER;
    public static bool CanEditSettings(UserRole r) => r is UserRole.SUPER_ADMIN or UserRole.MANAGER;
}

public static class SecurityHash
{
    public static string HashPassword(string raw, string salt = "medidesk_v1")
    {
        var input = Encoding.UTF8.GetBytes($"{salt}:{raw}");
        var hash = SHA256.HashData(input);
        var sb = new StringBuilder(hash.Length * 2);
        foreach (var b in hash)
            sb.Append(b.ToString("x2"));
        return sb.ToString();
    }
}
