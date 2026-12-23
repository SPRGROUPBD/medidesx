# MediDesk Windows Desktop (C# WPF + .NET 8)

Single-pharmacy desktop management application built with **C# WPF (.NET 8)** and local **SQLite** (`%LocalAppData%\MediDesk\medidesk_pharmacy.db`).

## Features
- **Role-based Login**: `admin`, `manager`, `pharma`, `sales` (default PIN: `1234`) with EN / বাংলা and Light / Dark theme toggles
- **POS Billing**: USB keyboard-wedge barcode scanner input, clicking any medicine opens the **Quantity & Course Selector** (direct qty input, quick chips `1/2/5/10/15/20/30`, Piece vs Strip toggle, course duration `1d/3d/7d/15d/1mo`, daily dose `1+0+0`, `1+0+1`, `1+1+1`, `4x`)
- **Multi-payment Checkout**: Cash, bKash, Nagad, Customer Due, Discount, VAT, Change, duplicate-invoice protection, and expired batch blocking
- **58mm / 80mm Thermal Receipt Printing** via Windows PrintDialog
- **Inventory & Batches**: Strip + loose piece tracking, stock ledger, expiry alerts, stock adjustment audit
- **Purchases, Customers/Suppliers, Accounts & Expenses**: Cash book, P&L summaries, CSV/Excel export, JSON backup

## Build EXE Locally (Windows)
```powershell
dotnet publish windows/MediDesk.Desktop/MediDesk.Desktop.csproj `
  -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -o windows/publish
```
The standalone executable will be generated at `windows/publish/MediDesk.exe`.

## Build Automatically on GitHub
Push to GitHub and open **Actions → Build Windows EXE** (or **Build Android APK**) to download `MediDesk-Windows-EXE` and `MediDesk-Android-APK` artifacts.
