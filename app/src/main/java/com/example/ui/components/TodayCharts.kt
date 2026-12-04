package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.HourlyFinancialBucket
import com.example.data.model.TodayFinancialSummary
import com.example.ui.theme.ColorExpense
import com.example.ui.theme.ColorIncome
import com.example.util.NumberFormatUtils

@Composable
fun TodayIncomeExpenseComparisonChart(
    income: Long,
    expense: Long,
    title: String = "نمودار مقایسه درآمد و هزینه امروز",
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    val maxVal = maxOf(income, expense, 1L)
    val total = (income + expense).coerceAtLeast(1L)
    val incomePct = if (income + expense > 0) (income.toFloat() / total) * 100f else 0f
    val expensePct = if (income + expense > 0) (expense.toFloat() / total) * 100f else 0f

    val animProgress = remember { Animatable(0f) }
    LaunchedEffect(income, expense) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, animationSpec = tween(600))
    }

    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val barTrackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("today_comparison_chart_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                val net = income - expense
                val netColor = if (net >= 0) ColorIncome else ColorExpense
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = netColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "تراز: ${if (net >= 0) "+" else ""}${NumberFormatUtils.formatWithCommas(net)} ریال",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = netColor
                        ),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (income == 0L && expense == 0L) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "هنوز تراکنشی برای این بازه ثبت نشده است.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 24.dp, horizontal = 12.dp)
                    )
                }
            } else {
                // Vertical 2-column chart
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                        val topPad = 14.dp.toPx()
                        val bottomPad = 6.dp.toPx()
                        val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(10f)

                        // 3 horizontal reference lines
                        for (step in 0..2) {
                            val y = topPad + (chartHeight * step / 2f)
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dash
                            )
                        }

                        val colWidth = (size.width * 0.24f).coerceAtMost(84.dp.toPx())
                        val corner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        val centerLeft = size.width * 0.28f - colWidth / 2f
                        val centerRight = size.width * 0.72f - colWidth / 2f

                        // Background tracks
                        drawRoundRect(
                            color = barTrackColor,
                            topLeft = Offset(centerLeft, topPad),
                            size = Size(colWidth, chartHeight),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = barTrackColor,
                            topLeft = Offset(centerRight, topPad),
                            size = Size(colWidth, chartHeight),
                            cornerRadius = corner
                        )

                        // Income column (right side in RTL = first visually)
                        val incomeRatio = (income.toFloat() / maxVal).coerceIn(0f, 1f) * animProgress.value
                        val incomeBarH = (chartHeight * incomeRatio).coerceAtLeast(if (income > 0) 8.dp.toPx() else 0f)
                        if (incomeBarH > 0f) {
                            drawRoundRect(
                                color = ColorIncome,
                                topLeft = Offset(centerRight, topPad + chartHeight - incomeBarH),
                                size = Size(colWidth, incomeBarH),
                                cornerRadius = corner
                            )
                        }

                        // Expense column
                        val expenseRatio = (expense.toFloat() / maxVal).coerceIn(0f, 1f) * animProgress.value
                        val expenseBarH = (chartHeight * expenseRatio).coerceAtLeast(if (expense > 0) 8.dp.toPx() else 0f)
                        if (expenseBarH > 0f) {
                            drawRoundRect(
                                color = ColorExpense,
                                topLeft = Offset(centerLeft, topPad + chartHeight - expenseBarH),
                                size = Size(colWidth, expenseBarH),
                                cornerRadius = corner
                            )
                        }
                    }
                }

                // Column labels & exact values aligned under columns
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(ColorIncome)
                            )
                            Text(
                                text = "درآمد (${NumberFormatUtils.toPersianDigits(String.format("%.0f%%", incomePct))})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${NumberFormatUtils.formatWithCommas(income)} ریال",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = ColorIncome
                            )
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(ColorExpense)
                            )
                            Text(
                                text = "هزینه (${NumberFormatUtils.toPersianDigits(String.format("%.0f%%", expensePct))})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${NumberFormatUtils.formatWithCommas(expense)} ریال",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = ColorExpense
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TodayHourlyBarChart(
    buckets: List<HourlyFinancialBucket>,
    title: String = "روند ساعتی درآمد و هزینه امروز",
    modifier: Modifier = Modifier
) {
    val maxBucketAmount = buckets.maxOfOrNull { maxOf(it.income, it.expense) }?.coerceAtLeast(1L) ?: 1L
    val hasAnyActivity = buckets.any { it.income > 0L || it.expense > 0L }
    var selectedIndex by remember(buckets) {
        mutableStateOf(buckets.indexOfLast { it.count > 0 }.takeIf { it >= 0 })
    }

    val animProgress = remember { Animatable(0f) }
    LaunchedEffect(buckets) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, animationSpec = tween(550))
    }

    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val selectedBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("today_hourly_chart_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(ColorIncome))
                        Text("واریز", style = MaterialTheme.typography.labelSmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(ColorExpense))
                        Text("برداشت", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (!hasAnyActivity) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "با ثبت اولین تراکنش امروز، نمودار ساعتی به صورت خودکار رسم می‌شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 20.dp, horizontal = 12.dp)
                    )
                }
            } else {
                // 6 grouped time-slot columns
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    buckets.forEachIndexed { index, bucket ->
                        val isSelected = selectedIndex == index
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) selectedBg else Color.Transparent)
                                .clickable { selectedIndex = index }
                                .padding(horizontal = 3.dp, vertical = 6.dp)
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                val barGap = 4.dp.toPx()
                                val barW = ((size.width - barGap) / 2f).coerceAtMost(14.dp.toPx()).coerceAtLeast(5.dp.toPx())
                                val totalPairW = barW * 2f + barGap
                                val startX = (size.width - totalPairW) / 2f
                                val maxH = (size.height - 6.dp.toPx()).coerceAtLeast(8f)
                                val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())

                                // Base line
                                drawLine(
                                    color = gridColor,
                                    start = Offset(0f, size.height - 1.dp.toPx()),
                                    end = Offset(size.width, size.height - 1.dp.toPx()),
                                    strokeWidth = 1.dp.toPx()
                                )

                                // Faint slot tracks
                                drawRoundRect(
                                    color = trackColor,
                                    topLeft = Offset(startX, size.height - maxH),
                                    size = Size(barW, maxH),
                                    cornerRadius = radius
                                )
                                drawRoundRect(
                                    color = trackColor,
                                    topLeft = Offset(startX + barW + barGap, size.height - maxH),
                                    size = Size(barW, maxH),
                                    cornerRadius = radius
                                )

                                val incH = if (bucket.income > 0L) {
                                    ((bucket.income.toFloat() / maxBucketAmount) * maxH * animProgress.value)
                                        .coerceAtLeast(6.dp.toPx())
                                } else 0f
                                val expH = if (bucket.expense > 0L) {
                                    ((bucket.expense.toFloat() / maxBucketAmount) * maxH * animProgress.value)
                                        .coerceAtLeast(6.dp.toPx())
                                } else 0f

                                if (incH > 0f) {
                                    drawRoundRect(
                                        color = ColorIncome,
                                        topLeft = Offset(startX, size.height - incH),
                                        size = Size(barW, incH),
                                        cornerRadius = radius
                                    )
                                }
                                if (expH > 0f) {
                                    drawRoundRect(
                                        color = ColorExpense,
                                        topLeft = Offset(startX + barW + barGap, size.height - expH),
                                        size = Size(barW, expH),
                                        cornerRadius = radius
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = bucket.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Interactive selected bucket detail pill
                val activeBucket = selectedIndex?.let { buckets.getOrNull(it) }
                if (activeBucket != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ساعت ${activeBucket.label} (${NumberFormatUtils.toPersianDigits(activeBucket.count.toString())} مورد)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "+${NumberFormatUtils.formatWithCommas(activeBucket.income)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ColorIncome
                                )
                                Text(
                                    text = "-${NumberFormatUtils.formatWithCommas(activeBucket.expense)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ColorExpense
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PeriodLargeNumbersSummaryCard(
    income: Long,
    expense: Long,
    transactionCount: Int,
    title: String,
    subtitle: String,
    onOpenReports: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val net = income - expense
    val netColor = if (net >= 0L) ColorIncome else ColorExpense

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("today_large_numbers_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                    )
                    Text(
                        text = "$subtitle • ${NumberFormatUtils.toPersianDigits(transactionCount.toString())} تراکنش",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onOpenReports != null) {
                    TextButton(
                        onClick = onOpenReports,
                        modifier = Modifier.testTag("today_open_reports_button")
                    ) {
                        Text("گزارش کامل", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Large Bold Income Box
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ColorIncome.copy(alpha = 0.11f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("today_income_large_box")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(ColorIncome)
                        )
                        Text(
                            text = "جمع درآمد (واریز)",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = ColorIncome
                            )
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = NumberFormatUtils.formatWithCommas(income),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 28.sp,
                                color = ColorIncome
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = "ریال",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = ColorIncome.copy(alpha = 0.85f)
                            ),
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
            }

            // Large Bold Expense Box
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ColorExpense.copy(alpha = 0.11f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("today_expense_large_box")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(ColorExpense)
                        )
                        Text(
                            text = "جمع هزینه (برداشت)",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = ColorExpense
                            )
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = NumberFormatUtils.formatWithCommas(expense),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 28.sp,
                                color = ColorExpense
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = "ریال",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = ColorExpense.copy(alpha = 0.85f)
                            ),
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
            }

            // Large Bold Net Flow Box
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("today_net_large_box")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "تراز خالص:",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${if (net > 0L) "+" else ""}${NumberFormatUtils.formatWithCommas(net)}",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 22.sp,
                                color = netColor
                            )
                        )
                        Text(
                            text = "ریال",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = netColor.copy(alpha = 0.85f)
                            ),
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TodayLargeNumbersSummaryCard(
    summary: TodayFinancialSummary,
    onOpenReports: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    PeriodLargeNumbersSummaryCard(
        income = summary.income,
        expense = summary.expense,
        transactionCount = summary.transactionCount,
        title = "درآمد و هزینه امروز",
        subtitle = "${summary.displayDate} (${NumberFormatUtils.toPersianDigits(summary.shamsiDate)})",
        onOpenReports = onOpenReports,
        modifier = modifier
    )
}

@Composable
fun DashboardTodayChartsSection(
    summary: TodayFinancialSummary,
    onOpenReports: () -> Unit,
    modifier: Modifier = Modifier
) {
    TodayLargeNumbersSummaryCard(
        summary = summary,
        onOpenReports = onOpenReports,
        modifier = modifier
    )
}
