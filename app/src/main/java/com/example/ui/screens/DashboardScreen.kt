package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PharmacySettings
import com.example.data.local.Sale
import com.example.data.local.UserAccount
import com.example.ui.components.*
import com.example.ui.i18n.*
import com.example.ui.state.DailyChartPoint
import com.example.ui.state.PeriodFinancials
import com.example.ui.theme.*
import com.example.util.UserRole

@Composable
fun DashboardScreen(
    user: UserAccount,
    role: UserRole,
    settings: PharmacySettings,
    today: PeriodFinancials,
    stockValue: Double,
    lowStockCount: Int,
    nearExpiryCount: Int,
    expiredCount: Int,
    receivables: Double,
    payables: Double,
    chartPoints: List<DailyChartPoint>,
    recentSales: List<Sale>,
    onLanguageChange: (AppLanguage) -> Unit,
    onNavigatePos: (openScanner: Boolean) -> Unit,
    onNavigateInventory: () -> Unit,
    onNavigateAccounts: () -> Unit,
    onNavigateAlerts: () -> Unit,
    onNavigateSalesHistory: () -> Unit,
    onOpenReceipt: (Long) -> Unit,
    onQuickExpense: () -> Unit
) {
    val s = LocalAppStrings.current
    val totalAlerts = lowStockCount + nearExpiryCount + expiredCount

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Emerald Header Cockpit
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(EmeraldDark, EmeraldPrimary, Color(0xFF108A64))
                        ),
                        shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = settings.pharmacyName,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${s.goodDay}, ${user.displayName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.88f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                RoleBadge(role = role, language = settings.language)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LanguageTogglePill(
                                current = settings.language,
                                onToggle = onLanguageChange,
                                containerColor = Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White
                            )
                            IconButton(
                                onClick = onNavigateAlerts,
                                modifier = Modifier.testTag("dashboard_alerts_button")
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (totalAlerts > 0) {
                                            Badge(containerColor = StatusDanger) {
                                                Text(totalAlerts.toString(), color = Color.White)
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.Outlined.Notifications,
                                        contentDescription = s.alertsTitle,
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }

                    // Prominent hero Today Sales & Profit summary inside header
                    Surface(
                        color = Color.White.copy(alpha = 0.13f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    s.todaySales,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                                Text(
                                    formatTaka(today.grossSales),
                                    style = MaterialTheme.typography.displaySmall.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 27.sp
                                    ),
                                    color = Color.White
                                )
                                Text(
                                    "${today.salesCount} invoices • ${s.cashCollected}: ${formatTaka(today.cashCollected + today.bkashCollected + today.nagadCollected)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                            if (role.canAccessAccounts) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        s.netProfit,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFB5FFE4)
                                    )
                                    Text(
                                        formatTaka(today.netProfit),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = Color(0xFFB5FFE4)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Actions Row
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionHeader(title = s.quickActions)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        label = s.newSale,
                        icon = Icons.Filled.PointOfSale,
                        color = EmeraldPrimary,
                        bg = MintContainer,
                        modifier = Modifier.weight(1f).testTag("qa_new_sale"),
                        onClick = { onNavigatePos(false) }
                    )
                    QuickActionTile(
                        label = s.scanBarcode,
                        icon = Icons.Filled.QrCodeScanner,
                        color = TealSecondary,
                        bg = TealContainer,
                        modifier = Modifier.weight(1f).testTag("qa_scan"),
                        onClick = { onNavigatePos(true) }
                    )
                    QuickActionTile(
                        label = s.addMedicine,
                        icon = Icons.Filled.Inventory2,
                        color = Color(0xFF1565C0),
                        bg = Color(0xFFE3F0FD),
                        modifier = Modifier.weight(1f).testTag("qa_inventory"),
                        onClick = onNavigateInventory
                    )
                    QuickActionTile(
                        label = s.addExpense,
                        icon = Icons.Filled.ReceiptLong,
                        color = StatusWarning,
                        bg = StatusWarningBg,
                        modifier = Modifier.weight(1f).testTag("qa_expense"),
                        onClick = onQuickExpense
                    )
                }
            }
        }

        // Alert Banner if low/near-expiry/expired
        if (totalAlerts > 0) {
            item {
                Surface(
                    color = if (expiredCount > 0) StatusDangerBg else StatusWarningBg,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, (if (expiredCount > 0) StatusDanger else StatusWarning).copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { onNavigateAlerts() }
                        .testTag("dashboard_alert_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background((if (expiredCount > 0) StatusDanger else StatusWarning).copy(alpha = 0.14f))
                        ) {
                            Icon(
                                Icons.Filled.WarningAmber,
                                contentDescription = s.alertsTitle,
                                tint = if (expiredCount > 0) StatusDanger else StatusWarning
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(s.alertsTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = InkPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (lowStockCount > 0) StatusPill("$lowStockCount ${s.lowStock}", StatusWarning, Color.White)
                                if (nearExpiryCount > 0) StatusPill("$nearExpiryCount ${s.nearExpiry}", StatusWarning, Color.White)
                                if (expiredCount > 0) StatusPill("$expiredCount ${s.expired}", StatusDanger, Color.White)
                            }
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = InkPrimary)
                    }
                }
            }
        }

        // KPI Grid
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        label = s.todayPurchases,
                        value = formatTaka(today.purchasesTotal),
                        icon = Icons.Filled.LocalShipping,
                        accentColor = TealSecondary,
                        accentBg = TealContainer,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        label = s.todayExpenses,
                        value = formatTaka(today.expensesTotal),
                        icon = Icons.Filled.MoneyOff,
                        accentColor = StatusDanger,
                        accentBg = StatusDangerBg,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateAccounts
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        label = s.stockValue,
                        value = formatTaka(stockValue),
                        subtitle = "${s.payables}: ${formatTaka(payables)}",
                        icon = Icons.Filled.Medication,
                        accentColor = EmeraldPrimary,
                        accentBg = MintContainer,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateInventory
                    )
                    KpiMetricCard(
                        label = if (role.canAccessAccounts) s.grossProfit else s.receivables,
                        value = formatTaka(if (role.canAccessAccounts) today.grossProfit else receivables),
                        subtitle = "${s.receivables}: ${formatTaka(receivables)}",
                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                        accentColor = StatusInfo,
                        accentBg = StatusInfoBg,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateAccounts
                    )
                }
            }
        }

        // Today Payment Mix Bar
        item {
            val totalMix = (today.cashCollected + today.bkashCollected + today.nagadCollected + today.creditDueIssued).coerceAtLeast(1.0)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.paymentMix, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        if (today.cashCollected > 0) Box(Modifier.fillMaxHeight().weight((today.cashCollected / totalMix).toFloat()).background(PayCashColor))
                        if (today.bkashCollected > 0) Box(Modifier.fillMaxHeight().weight((today.bkashCollected / totalMix).toFloat()).background(PayBkashColor))
                        if (today.nagadCollected > 0) Box(Modifier.fillMaxHeight().weight((today.nagadCollected / totalMix).toFloat()).background(PayNagadColor))
                        if (today.creditDueIssued > 0) Box(Modifier.fillMaxHeight().weight((today.creditDueIssued / totalMix).toFloat()).background(PayDueColor))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MixLegend(s.cash, today.cashCollected, PayCashColor)
                        MixLegend(s.bkash, today.bkashCollected, PayBkashColor)
                        MixLegend(s.nagad, today.nagadCollected, PayNagadColor)
                        MixLegend(s.due, today.creditDueIssued, PayDueColor)
                    }
                }
            }
        }

        // 7-Day Sales & Profit Canvas Chart
        if (chartPoints.isNotEmpty()) {
            item {
                val maxVal = chartPoints.maxOf { maxOf(it.sales, it.profit) }.coerceAtLeast(100.0)
                val salesColor = EmeraldPrimary
                val profitColor = EmeraldLight
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(s.last7Days, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                DotLabel(s.todaySales.replace("Today ", ""), salesColor)
                                if (role.canAccessAccounts) DotLabel(s.grossProfit.replace("Gross ", ""), profitColor)
                            }
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                        ) {
                            val groupW = size.width / chartPoints.size
                            val barW = (groupW * 0.28f).coerceAtMost(26f)
                            val bottomPad = 6f
                            val chartH = size.height - bottomPad
                            chartPoints.forEachIndexed { idx, pt ->
                                val cx = idx * groupW + groupW / 2f
                                val sH = ((pt.sales / maxVal) * chartH).toFloat().coerceAtLeast(4f)
                                drawRoundRect(
                                    color = salesColor,
                                    topLeft = Offset(cx - barW - 2f, chartH - sH),
                                    size = Size(barW, sH),
                                    cornerRadius = CornerRadius(6f, 6f)
                                )
                                if (role.canAccessAccounts) {
                                    val pH = ((pt.profit / maxVal) * chartH).toFloat().coerceAtLeast(4f)
                                    drawRoundRect(
                                        color = profitColor,
                                        topLeft = Offset(cx + 2f, chartH - pH),
                                        size = Size(barW, pH),
                                        cornerRadius = CornerRadius(6f, 6f)
                                    )
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                            chartPoints.forEach {
                                Text(it.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Recent Invoices
        item {
            SectionHeader(
                title = s.recentSales,
                actionLabel = s.viewAll,
                onAction = onNavigateSalesHistory,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        if (recentSales.isEmpty()) {
            item {
                Text(
                    s.noSalesYet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        } else {
            items(recentSales.take(5), key = { it.id }) { sale ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { onOpenReceipt(sale.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    sale.invoiceNo,
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (sale.status == "RETURNED") {
                                    StatusPill("RETURNED", StatusDanger, StatusDangerBg)
                                } else if (sale.dueAmount > 0) {
                                    StatusPill("${s.due}: ${formatTaka(sale.dueAmount)}", StatusDanger, StatusDangerBg)
                                } else {
                                    StatusPill("PAID", StatusSuccess, StatusSuccessBg)
                                }
                            }
                            Text(
                                "${sale.customerName} • ${formatDateTime(sale.saleDate)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            formatTaka(sale.netTotal),
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    color: Color,
    bg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(bg)
            ) {
                Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(21.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MixLegend(label: String, amount: Double, color: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            formatTaka(amount),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
        )
    }
}

@Composable
private fun DotLabel(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
