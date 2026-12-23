package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.local.PharmacySettings
import com.example.data.repository.SaleReceiptData
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.formatDateTime
import com.example.ui.i18n.formatTaka
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusDangerBg
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessBg
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningBg
import com.example.util.UserRole

@Composable
fun StatusPill(
    text: String,
    fgColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            color = fgColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun RoleBadge(role: UserRole, language: AppLanguage, modifier: Modifier = Modifier) {
    val label = if (language == AppLanguage.BN) role.labelBn else role.labelEn
    val (fg, bg) = when (role) {
        UserRole.SUPER_ADMIN -> StatusSuccess to StatusSuccessBg
        UserRole.MANAGER -> Color(0xFF1565C0) to Color(0xFFE3F0FD)
        UserRole.PHARMACIST -> Color(0xFF00695C) to Color(0xFFD9F3EE)
        UserRole.SALES_STAFF -> StatusWarning to StatusWarningBg
    }
    StatusPill(text = label, fgColor = fg, bgColor = bg, modifier = modifier)
}

@Composable
fun LanguageTogglePill(
    current: AppLanguage,
    onToggle: (AppLanguage) -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.2f),
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    modifier: Modifier = Modifier
) {
    val next = if (current == AppLanguage.EN) AppLanguage.BN else AppLanguage.EN
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.3f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable { onToggle(next) }
            .testTag("language_toggle_pill")
    ) {
        Text(
            text = if (current == AppLanguage.EN) "বাংলা" else "EN",
            color = contentColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
fun KpiMetricCard(
    label: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector,
    accentColor: Color,
    accentBg: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val cardMod = if (onClick != null) modifier.clickable { onClick() } else modifier
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = cardMod
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accentBg)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_shelf),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(150.dp)
                .clip(RoundedCornerShape(20.dp))
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ThermalReceiptDialog(
    receipt: SaleReceiptData,
    settings: PharmacySettings,
    onPrint: () -> Unit,
    onSharePdf: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val sale = receipt.sale
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.receiptTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    StatusPill(
                        text = "${settings.thermalWidthMm}mm",
                        fgColor = StatusSuccess,
                        bgColor = StatusSuccessBg
                    )
                }

                // Monospace thermal paper preview
                Surface(
                    color = Color(0xFFFAFBF9),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFD5DDD8)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            settings.pharmacyName,
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color.Black,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "${settings.pharmacyAddress}\nTel: ${settings.pharmacyPhone} | Lic: ${settings.licenseNo}",
                            fontFamily = MonoFontFamily,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            color = Color(0xFF333333),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color(0xFFB8C2BC))
                        ReceiptLine("${s.invoiceNo}: ${sale.invoiceNo}", formatDateTime(sale.saleDate), bold = true)
                        ReceiptLine(s.customer, sale.customerName)
                        if (sale.status == "RETURNED") {
                            StatusPill("RETURNED", StatusDanger, StatusDangerBg)
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color(0xFFB8C2BC))
                        receipt.items.forEach { item ->
                            val uTag = if (item.isPieceMode) s.pcsShort else s.stripShort
                            val dTag = if (item.doseNote.isNotBlank()) " • ${item.doseNote}" else ""
                            ReceiptLine(item.medicineName, formatTaka(item.lineTotal), bold = true)
                            Text(
                                "  ${s.batch}: ${item.batchNo} • ${item.qty} $uTag x ${formatTaka(item.unitPrice)}$dTag",
                                fontFamily = MonoFontFamily,
                                fontSize = 10.sp,
                                color = Color(0xFF444444)
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color(0xFFB8C2BC))
                        ReceiptLine(s.subtotal, formatTaka(sale.subtotal))
                        if (sale.discountAmount > 0) ReceiptLine(s.discount, "-${formatTaka(sale.discountAmount)}")
                        if (sale.vatAmount > 0) ReceiptLine(s.vat, formatTaka(sale.vatAmount))
                        ReceiptLine(s.netTotal, formatTaka(sale.netTotal), bold = true)
                        Spacer(Modifier.height(2.dp))
                        if (sale.cashPaid > 0) ReceiptLine(s.cash, formatTaka(sale.cashPaid))
                        if (sale.bkashPaid > 0) ReceiptLine(s.bkash, formatTaka(sale.bkashPaid))
                        if (sale.nagadPaid > 0) ReceiptLine(s.nagad, formatTaka(sale.nagadPaid))
                        if (sale.dueAmount > 0) ReceiptLine(s.due, formatTaka(sale.dueAmount), bold = true)
                        if (sale.changeAmount > 0) ReceiptLine(s.changeReturn, formatTaka(sale.changeAmount))
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color(0xFFB8C2BC))
                        Text(
                            settings.receiptFooter,
                            fontFamily = MonoFontFamily,
                            fontSize = 9.5.sp,
                            color = Color(0xFF555555),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSharePdf,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("receipt_share_pdf")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.sharePdf, maxLines = 1)
                    }
                    Button(
                        onClick = onPrint,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("receipt_print_thermal")
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.printThermal, maxLines = 1)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(s.close)
                }
            }
        }
    }
}

@Composable
private fun ReceiptLine(left: String, right: String, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = left,
            fontFamily = MonoFontFamily,
            fontSize = 11.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = Color.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = right,
            fontFamily = MonoFontFamily,
            fontSize = 11.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = Color.Black
        )
    }
}
