package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Transaction
import com.example.ui.theme.*
import com.example.util.NumberFormatUtils

@Composable
fun TransactionItemCard(
    transaction: Transaction,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }

    val (badgeColor, badgeBgColor, icon) = if (transaction.isTransfer) {
        Triple(ColorTransfer, ColorTransferLight, Icons.Default.SwapHoriz)
    } else {
        getCategoryStyling(transaction.category, transaction.isDeposit)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("transaction_item_${transaction.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Category Icon Badge
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(badgeBgColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = transaction.category,
                    tint = badgeColor,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Main Info
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = transaction.description.ifBlank { transaction.category },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Bank & Card tag
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "${transaction.bankName} (${NumberFormatUtils.toPersianDigits(transaction.cardNumber)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    // Category pill
                    Surface(
                        color = badgeBgColor,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (transaction.isTransfer) "انتقال بین حساب" else transaction.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    // Balance if present
                    if (transaction.balance != null && transaction.balance > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "مانده: ${NumberFormatUtils.formatWithCommas(transaction.balance)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Amount & Date
            Column(
                horizontalAlignment = Alignment.End
            ) {
                val amountPrefix = when {
                    transaction.isTransfer -> "⇄ "
                    transaction.isDeposit -> "+ "
                    else -> "- "
                }
                val amountColor = when {
                    transaction.isTransfer -> ColorTransfer
                    transaction.isDeposit -> ColorIncome
                    else -> ColorExpense
                }

                Text(
                    text = "$amountPrefix${NumberFormatUtils.formatWithCommas(transaction.amount)}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    ),
                    color = amountColor
                )

                Text(
                    text = "ریال",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "${NumberFormatUtils.toPersianDigits(transaction.shamsiDate)} - ${NumberFormatUtils.toPersianDigits(transaction.timeString)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

fun getCategoryStyling(category: String, isDeposit: Boolean): Triple<Color, Color, ImageVector> {
    return when (category) {
        "خرید" -> Triple(ColorShopping, ColorShoppingLight, Icons.Default.ShoppingCart)
        "انتقال" -> Triple(ColorTransfer, ColorTransferLight, Icons.Default.SwapHoriz)
        "درآمد" -> Triple(ColorIncome, ColorIncomeLight, Icons.Default.ArrowDownward)
        "هزینه" -> Triple(ColorExpense, ColorExpenseLight, Icons.Default.ArrowUpward)
        "سایر" -> Triple(ColorOther, ColorOtherLight, Icons.Default.Receipt)
        else -> if (isDeposit) {
            Triple(ColorIncome, ColorIncomeLight, Icons.Default.ArrowDownward)
        } else {
            Triple(ColorExpense, ColorExpenseLight, Icons.Default.ArrowUpward)
        }
    }
}
