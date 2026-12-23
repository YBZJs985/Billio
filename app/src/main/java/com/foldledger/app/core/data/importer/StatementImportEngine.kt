package com.foldledger.app.core.data.importer

import com.foldledger.app.core.database.dao.DedupTxProjection
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.math.BigDecimal
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class LocalStatementParser(
    private val existingTransactionsProvider: () -> List<TransactionEntity> = { emptyList() },
    private val existingCategoriesProvider: () -> List<CategoryEntity> = { emptyList() }
) : StatementParser {
    override val sourceId: String = "foldledger_local_universal"
    override val displayName: String = "钱迹 / 小星记账 / 小黑记账 / 通用表格解析器"

    override fun supports(fileName: String, headerSample: String): Boolean {
        val lowerName = fileName.trim().lowercase(Locale.ROOT)
        return lowerName.endsWith(".xls") || lowerName.endsWith(".xlsx") || lowerName.endsWith(".csv") || headerSample.contains("金额")
    }

    override suspend fun parse(inputStream: InputStream, fileName: String): ImportPreviewResult {
        val bytes = inputStream.readBytes()
        val analysis = StatementImportEngine.parseAndAnalyze(
            bytes = bytes,
            fileName = fileName,
            existingTransactions = existingTransactionsProvider(),
            existingCategories = existingCategoriesProvider(),
            committedFileSha256s = emptySet()
        )
        return ImportPreviewResult(
            sourceApp = analysis.sourceApp,
            totalRows = analysis.totalDataRows,
            candidates = analysis.candidates,
            unknownCategoryPairs = analysis.categoryMappings
                .filter { it.confidence == MappingConfidence.NEEDS_USER_CHOICE }
                .map { it.key.rawPrimaryCategory to it.key.rawSubCategory }
                .toSet(),
            duplicateFingerprints = analysis.candidates
                .filter { it.duplicateStatus != DuplicateStatus.NONE }
                .map { it.dedupFingerprint }
                .toSet(),
            errors = analysis.issues.map {
                ImportRowError(
                    rowIndex = it.rowIndex,
                    rawContentPreview = it.rawSummary,
                    reason = it.reason
                )
            }
        )
    }
}

object StatementImportEngine {

    private val json = Json { encodeDefaults = false }

    private val dateTimeFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyyMMdd HHmmss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy-M-d H:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy/M/d H:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-M-d H:mm"),
        DateTimeFormatter.ofPattern("yyyy/M/d H:mm")
    )

    private val dateOnlyFormatters = listOf(
        DateTimeFormatter.BASIC_ISO_DATE,
        DateTimeFormatter.ofPattern("yyyy-MM-dd"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd"),
        DateTimeFormatter.ofPattern("yyyy.MM.dd"),
        DateTimeFormatter.ofPattern("yyyy-M-d"),
        DateTimeFormatter.ofPattern("yyyy/M/d")
    )

    private val unsupportedSpecialTypes = setOf(
        "转账", "账户互转", "转入", "转出", "不计收支", "余额调整", "借贷", "还款", "垫付", "报销", "退款", "transfer"
    )

    fun parseAndAnalyze(
        bytes: ByteArray,
        fileName: String,
        existingTransactions: List<TransactionEntity>,
        existingCategories: List<CategoryEntity>,
        committedFileSha256s: Set<String>,
        overrideMapping: ImportColumnMapping? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ImportAnalysisResult {
        val projections = existingTransactions
            .asSequence()
            .filter { !it.isDeleted }
            .map {
                DedupTxProjection(
                    type = it.type,
                    amountMinor = it.amountMinor,
                    occurredAtEpochMs = it.occurredAtEpochMs,
                    note = it.note,
                    dedupFingerprint = it.dedupFingerprint,
                    externalRef = it.externalRef
                )
            }
            .toList()
        return parseAndAnalyzeFromProjections(
            bytes = bytes,
            fileName = fileName,
            existingProjections = projections,
            deletedRefs = existingTransactions.filter { it.isDeleted }.mapNotNull { it.externalRef }.toSet(),
            existingCategories = existingCategories,
            committedFileSha256s = committedFileSha256s,
            overrideMapping = overrideMapping,
            zoneId = zoneId
        )
    }

    fun parseAndAnalyzeFromProjections(
        bytes: ByteArray,
        fileName: String,
        existingProjections: List<DedupTxProjection>,
        existingCategories: List<CategoryEntity>,
        committedFileSha256s: Set<String>,
        overrideMapping: ImportColumnMapping? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
        deletedRefs: Set<String> = emptySet(),
        pendingPayments: List<DedupTxProjection> = emptyList(),
        existingFlowRefs: Set<String> = emptySet()
    ): ImportAnalysisResult {
        val fileSha256 = sha256Hex(bytes)
        val isSameFilePreviouslyImported = fileSha256 in committedFileSha256s
        val sheet = SpreadsheetReader.read(bytes, fileName)
        val xiaoxing = sheet.isXiaoxing
        val detected = when {
            xiaoxing -> Xiaoxing.mapping
            sheet.splitLedger -> DetectedImportMapping("多工作表", ImportColumnMapper.detectProfileAndMapping(sheet.headers).mapping)
            else -> ImportColumnMapper.detectProfileAndMapping(sheet.headers)
        }
        val mapping = if (xiaoxing) detected.mapping else overrideMapping ?: detected.mapping

        val payment = detected.sourceApp in paymentSources
        val packetRows = hashSetOf<Int>()
        val signedColumn = (mapping.signedBankAmount || !payment) && mapping.typeCol == null && sheet.rows.any { row ->
            row.cells.getOrNull(mapping.amountCol ?: -1)?.trim()?.startsWith("-") == true
        }
        val headers = sheet.headers.map { it.trim().replace(" ","") }
        val currency = headers.indexOfFirst { it in setOf("币种","交易币种","货币","货币种类") }
        val classifier = PaymentCategories(existingCategories)
        val status = headers.indexOfFirst { it in setOf("交易状态", "当前状态", "状态") }
        val description = headers.indices.filter { headers[it] in setOf("商品", "商品说明", "商品名称", "交易摘要", "摘要", "用途", "交易用途", "附言", "备注","交易附言","交易说明") }
        val kindCol = headers.indexOfFirst { it in setOf("交易类型", "交易分类", "业务类型") }
        val nearby = if (payment) (existingProjections + pendingPayments).groupBy { it.type to it.amountMinor }
            .mapValues { (_, rows) -> rows.map { it.occurredAtEpochMs }.sorted() } else emptyMap()
        fun overlaps(row: ParsedRecordCandidate): Boolean {
            val times = nearby[row.type to row.amountMinor] ?: return false
            val start = times.binarySearch(row.occurredAtEpochMs - 90_000)
            return start >= 0 || (times.getOrNull(-start - 1) ?: Long.MAX_VALUE) <= row.occurredAtEpochMs + 90_000
        }
        val existingExternalRefs = existingProjections.mapNotNull { it.externalRef?.trim()?.takeIf(String::isNotEmpty) }.toHashSet()
        val qianji = if (detected.sourceApp in ledgerImportSources) {
            QianjiProfile(headers, existingFlowRefs, existingExternalRefs, detected.sourceApp)
        } else null
        // Distinct QianJi IDs can represent identical purchases. Keep cross-source checks.
        val comparable = if (qianji == null) existingProjections else existingProjections.filterNot {
            it.sourceApp == detected.sourceApp && !it.externalRef.isNullOrBlank()
        }
        val existingFingerprints = comparable.mapNotNull { it.dedupFingerprint?.trim()?.takeIf(String::isNotEmpty) }.toHashSet()
        val existingDbKeys = comparable.map {
            buildDbMatchKey(it.type, it.amountMinor, it.occurredAtEpochMs, it.note)
        }.toHashSet()

        val rawCandidates = ArrayList<ParsedRecordCandidate>()
        val issues = ArrayList<ImportRowIssue>()

        if (!mapping.isReadyForImport) {
            issues.add(
                ImportRowIssue(
                    rowIndex = 1,
                    issueType = ImportIssueType.EMPTY_REQUIRED_FIELD,
                    rawSummary = sheet.headers.joinToString(" | ").take(60),
                    reason = "请选择日期、金额和收支方向"
                )
            )
        } else {
            for (row in sheet.rows) {
                val cells = row.cells
                if (sheet.splitLedger && (cells[1] !in setOf("支出", "收入") ||
                        cells[8].uppercase() !in setOf("", "人民币", "CNY", "RMB"))) {
                    issues += ImportRowIssue(row.rowNumber, ImportIssueType.UNSUPPORTED_TYPE, "",
                        "「${cells[9]}」工作表为非收支记录、方向冲突或非人民币，未导入")
                    continue
                }
                if (xiaoxing && cells[14].isNotBlank()) {
                    issues += ImportRowIssue(row.rowNumber, ImportIssueType.UNSUPPORTED_TYPE, "", cells[14])
                    continue
                }
                val rawDate = mapping.dateCol?.let { cells.getOrElse(it) { "" } }.orEmpty().trim()
                val rawTime = mapping.timeCol?.let { cells.getOrElse(it) { "" } }.orEmpty().trim()
                val combinedDateTime = if (rawTime.isNotEmpty() && !rawDate.contains(':')) "$rawDate $rawTime" else rawDate
                val occurredAtEpochMs = parseEpochMs(combinedDateTime, zoneId)
                if (occurredAtEpochMs == null) {
                    issues.add(
                        ImportRowIssue(
                            rowIndex = row.rowNumber,
                            issueType = ImportIssueType.INVALID_DATE,
                            rawSummary = "日期=$rawDate",
                            reason = "日期格式无法解析：$rawDate"
                        )
                    )
                    continue
                }

                val state = cells.getOrNull(status).orEmpty().trim()
                val kind = cells.getOrNull(kindCol).orEmpty().trim()
                val packet = payment && PaymentStatus.packet(kind)
                val direction = if (packet) PaymentStatus.packetDirection(state) else ""
                val typeCell = mapping.typeCol?.let { cells.getOrElse(it) { "" } }.orEmpty().trim().let {
                    if (packet && (it.isBlank() || mapping.typeCol == kindCol)) direction else it
                }
                val rawAmountText = mapping.amountCol?.let { cells.getOrElse(it) { "" } }.orEmpty().trim()
                val rawTypeText = when {
                    sheet.splitLedger -> cells[1]
                    payment || qianji != null || mapping.typeCol != null -> typeCell
                    mapping.direction == ImportDirection.EXPENSE -> "支出"
                    mapping.direction == ImportDirection.INCOME -> "收入"
                    else -> typeCell
                }
                val detail = if (payment) description.mapNotNull { cells.getOrNull(it) }
                    .map(String::trim).filterNot { it in setOf("", "/", "-", "无") }.distinct() else emptyList()
                if (payment) {
                    val currencyName = cells.getOrNull(currency)?.trim().orEmpty()
                    val reason = when {
                        mapping.refundOriginalRefCol?.let { cells.getOrNull(it)?.trim().orEmpty() !in setOf("","/","-","无") } == true -> "关联退款，不计作普通收入"
                        currencyName !in setOf("", "人民币", "CNY", "RMB", "人民币元", "人民币现钞", "156") -> "非人民币或币种不明确"
                        else -> PaymentStatus.reason(state.takeIf { status>=0 },kind,detail.joinToString(" "))
                            ?: when {
                                direction.isNotEmpty() && resolveTransactionType(direction,1) != resolveTransactionType(rawTypeText,1) -> "红包方向与状态冲突"
                                rawTypeText.isBlank() && !(mapping.signedBankAmount && mapping.typeCol==null &&
                                    (signedColumn || rawAmountText.startsWith("+"))) -> "缺少收支方向"
                                else -> null
                            }
                    }
                    if (reason!=null) {
                        issues.add(ImportRowIssue(row.rowNumber,ImportIssueType.UNSUPPORTED_TYPE,"",reason))
                        continue
                    }
                }
                val parsedAmountSigned = parseYuanSignedToMinor(rawAmountText, (payment || qianji != null) && sheet.format != ImportFileFormat.CSV)
                if (parsedAmountSigned == null || parsedAmountSigned == Long.MIN_VALUE || (payment && parsedAmountSigned == 0L)) {
                    issues.add(
                        ImportRowIssue(
                            rowIndex = row.rowNumber,
                            issueType = ImportIssueType.INVALID_AMOUNT,
                            rawSummary = "类型=$rawTypeText 金额=$rawAmountText",
                            reason = "金额为零、格式非法或小数超过2位：$rawAmountText"
                        )
                    )
                    continue
                }

                if (qianji != null) {
                    val result = qianji.read(row, rawTypeText, parsedAmountSigned, occurredAtEpochMs, mapping)
                    if (result != null) {
                        issues.add(result)
                        continue
                    }
                    if (rawTypeText == "转账" || rawTypeText == "还款") continue
                }

                // Many exports store both income and expenses as positive absolute amounts.
                // A blank direction never means income unless the sign convention is known.
                if (!payment && rawTypeText.isBlank() && (mapping.typeCol != null ||
                        (mapping.direction != ImportDirection.SIGNED && !signedColumn && !rawAmountText.startsWith("+")))) {
                    issues += ImportRowIssue(row.rowNumber, ImportIssueType.EMPTY_REQUIRED_FIELD, "",
                        "无法判断收支方向，请选择支出、收入或对应的收支列")
                    continue
                }
                val refundOriginalRef = mapping.refundOriginalRefCol?.let { cells.getOrElse(it) { "" } }
                    ?.trim()?.takeIf { it.isNotEmpty() && it.length <= 256 }
                val explicitRefund = refundOriginalRef != null && rawTypeText.lowercase(Locale.ROOT) in setOf("退款", "refund")
                val resolvedType = if (explicitRefund) TransactionType.INCOME else resolveTransactionType(rawTypeText, parsedAmountSigned)
                if (resolvedType == null) {
                    val label = rawTypeText.ifEmpty { "未知" }
                    issues.add(
                        ImportRowIssue(
                            rowIndex = row.rowNumber,
                            issueType = ImportIssueType.UNSUPPORTED_TYPE,
                            rawSummary = "类型=$label",
                            reason = "特殊账单类型「$label」不自动计入普通收支",
                            suggestedHandling = "已默认跳过，防止转账或内部流转污染收支统计"
                        )
                    )
                    continue
                }

                if (resolvedType == TransactionType.INCOME && parsedAmountSigned < 0L && !explicitRefund) {
                    issues.add(
                        ImportRowIssue(
                            rowIndex = row.rowNumber,
                            issueType = ImportIssueType.INVALID_AMOUNT,
                            rawSummary = "类型=$rawTypeText 金额=$rawAmountText",
                            reason = "收入记录金额为负数（$rawAmountText），请核对是否为退款冲正"
                        )
                    )
                    continue
                }

                val absAmountMinor = kotlin.math.abs(parsedAmountSigned)
                var rawPrimary = mapping.primaryCategoryCol?.let { cells.getOrElse(it) { "" } }.orEmpty().trim().ifEmpty { "其他" }
                var rawSub = mapping.subCategoryCol?.let { cells.getOrElse(it) { "" } }?.trim()?.takeIf { it.isNotEmpty() }
                var note = mapping.noteCol?.let { cells.getOrElse(it) { "" } }.orEmpty().trim()
                val merchant = mapping.merchantCol?.let { cells.getOrElse(it) { "" } }?.trim()?.takeIf { it.isNotEmpty() }
                if (payment) {
                    val product = (detail + note).filterNot { it in setOf("", "/", "-", "无") }.distinct().joinToString(" · ")
                    if (packet) packetRows.add(row.rowNumber)
                    note = listOfNotNull(kind.takeIf { packet },product.takeIf { it.isNotBlank() },merchant).distinct().joinToString(" · ").take(80)
                    val category = classifier.classify(resolvedType,rawPrimary,rawSub,merchant,product,kind)
                    rawPrimary = category.first
                    rawSub = category.second
                }
                val externalRef = mapping.externalRefCol?.let { cells.getOrElse(it) { "" } }?.trim()?.takeIf { it !in setOf("", "/", "-", "无") }

                val rawIncludeTotals = mapping.includeInTotalsCol?.let { cells.getOrElse(it) { "" } }?.trim()
                val rawIncludeBudget = mapping.includeInBudgetCol?.let { cells.getOrElse(it) { "" } }?.trim()
                val includeInTotals = parseBooleanFlag(rawIncludeTotals, defaultVal = true)
                val includeInBudget = parseBooleanFlag(rawIncludeBudget, defaultVal = true)

                val extraMap = linkedMapOf<String, String>()
                qianji?.metadata(cells, extraMap)
                extraMap["source_app"] = detected.sourceApp
                extraMap["raw_category"] = rawPrimary
                if (refundOriginalRef != null && resolvedType == TransactionType.INCOME &&
                    (explicitRefund || rawPrimary == "退款" || rawSub == "退款")) {
                    extraMap["refund_of_ref"] = refundOriginalRef
                }
                if (rawSub != null) extraMap["raw_sub_category"] = rawSub
                mapping.ledgerBookCol?.let { col ->
                    cells.getOrElse(col) { "" }.trim().takeIf { it.isNotEmpty() }?.let { extraMap["ledger_book"] = it }
                }
                if (!rawIncludeTotals.isNullOrEmpty()) extraMap["raw_include_in_totals"] = rawIncludeTotals
                if (!rawIncludeBudget.isNullOrEmpty()) extraMap["raw_include_in_budget"] = rawIncludeBudget
                mapping.splitDetailCol?.let { col ->
                    cells.getOrElse(col) { "" }.trim().takeIf { it.isNotEmpty() }?.let { extraMap["split_detail"] = it }
                }
                val images = mapping.imageCols.mapNotNull { col ->
                    cells.getOrElse(col) { "" }.trim().takeIf { it.isNotEmpty() }
                }
                if (images.isNotEmpty()) extraMap["images"] = images.joinToString(",")
                val extraJson = if (extraMap.isEmpty()) null else json.encodeToString(extraMap)

                val contentFp = sha256Hex(
                    "${resolvedType.name}|$absAmountMinor|$occurredAtEpochMs|${norm(rawPrimary)}|${norm(rawSub)}|${norm(note)}|${norm(merchant)}".toByteArray()
                )
                val dbMatchFp = buildDbMatchKey(resolvedType, absAmountMinor, occurredAtEpochMs, note)

                rawCandidates.add(
                    ParsedRecordCandidate(
                        rowIndex = row.rowNumber,
                        type = resolvedType,
                        amountMinor = absAmountMinor,
                        occurredAtEpochMs = occurredAtEpochMs,
                        rawPrimaryCategory = rawPrimary,
                        rawSubCategory = rawSub,
                        note = note,
                        merchant = merchant,
                        dedupFingerprint = contentFp,
                        dbMatchFingerprint = dbMatchFp,
                        externalRef = externalRef,
                        includeInTotals = includeInTotals,
                        includeInBudget = includeInBudget,
                        extraMetadataJson = extraJson,
                        isZeroAmount = absAmountMinor == 0L
                    )
                )
            }
        }

        // 统计同文件内完全相同内容指纹出现次数（绝不静默合并，而是两条均保留并标记为疑似重复）
        val inFileFingerprintCounts = rawCandidates.groupingBy { it.dedupFingerprint }.eachCount()

        val seenRefs = mutableSetOf<String>()
        val seenPayments = hashMapOf<Pair<TransactionType, Long>, java.util.TreeSet<Long>>()
        // Index identified payments first so a missing reference cannot bypass dedup by file order.
        if (payment) rawCandidates.filter { it.externalRef != null }.forEach {
            seenPayments.getOrPut(it.type to it.amountMinor) { java.util.TreeSet() }.add(it.occurredAtEpochMs)
        }
        val finalCandidates = rawCandidates.map { candidate ->
            when {
                candidate.externalRef != null && (!seenRefs.add(candidate.externalRef) || qianji?.duplicateRows?.contains(candidate.rowIndex) == true) -> candidate.copy(
                    duplicateStatus = DuplicateStatus.EXACT_DUPLICATE,
                    duplicateReason = "本文件交易单号重复", defaultAction = DuplicateAction.SKIP
                )
                payment && candidate.externalRef == null && seenPayments.getOrPut(candidate.type to candidate.amountMinor) {
                    java.util.TreeSet()
                }.let { times ->
                    val previous = times.ceiling(candidate.occurredAtEpochMs - 90_000)
                    if (previous != null && previous <= candidate.occurredAtEpochMs + 90_000) true
                    else { times.add(candidate.occurredAtEpochMs); false }
                } -> candidate.copy(
                    duplicateStatus = DuplicateStatus.SUSPECTED_DUPLICATE,
                    duplicateReason = "本文件无单号记录在 90 秒内同向同额，请核对", defaultAction = DuplicateAction.SKIP
                )
                // Older versions rejected packet rows. Re-evaluate only identified packets, including tombstones.
                isSameFilePreviouslyImported && (candidate.rowIndex !in packetRows || candidate.externalRef == null ||
                    candidate.externalRef in deletedRefs) -> candidate.copy(
                    duplicateStatus = DuplicateStatus.EXACT_DUPLICATE,
                    duplicateReason = "当前文件已导入过，此记录已存在",
                    defaultAction = DuplicateAction.SKIP
                )
                candidate.externalRef != null && (candidate.externalRef in existingExternalRefs ||
                    (qianji != null && candidate.externalRef in existingFlowRefs)) -> candidate.copy(
                    duplicateStatus = DuplicateStatus.EXACT_DUPLICATE,
                    duplicateReason = "交易单号与已有账单完全一致",
                    defaultAction = DuplicateAction.SKIP
                )
                candidate.dedupFingerprint in existingFingerprints || candidate.dbMatchFingerprint in existingDbKeys -> candidate.copy(
                    duplicateStatus = DuplicateStatus.SUSPECTED_DUPLICATE,
                    duplicateReason = "与库中已有账单时间、金额及内容高度相似",
                    defaultAction = DuplicateAction.SKIP
                )
                overlaps(candidate) -> candidate.copy(
                    duplicateStatus = DuplicateStatus.SUSPECTED_DUPLICATE,
                    duplicateReason = "90 秒内已有同方向同金额账单，请核对支付渠道", defaultAction = DuplicateAction.SKIP
                )
                !payment && qianji == null && (inFileFingerprintCounts[candidate.dedupFingerprint] ?: 0) > 1 -> candidate.copy(
                    duplicateStatus = DuplicateStatus.SUSPECTED_DUPLICATE,
                    duplicateReason = "源文件内存在完全相同的多笔记录（已默认保留，请核对是否为真实多笔消费）",
                    defaultAction = DuplicateAction.KEEP
                )
                else -> candidate
            }
        }

        val categoryGroups = CategoryAutoMatcher.buildCategoryMappingGroups(finalCandidates, existingCategories)
        val expenses = finalCandidates.filter { it.type == TransactionType.EXPENSE }
        val incomes = finalCandidates.filter { it.type == TransactionType.INCOME }
        val totalExpenseMinor = expenses.sumOf { it.amountMinor }
        val totalIncomeMinor = incomes.sumOf { it.amountMinor }

        return ImportAnalysisResult(
            sourceApp = detected.sourceApp,
            fileFormat = sheet.format,
            detectedEncoding = sheet.detectedEncoding,
            fileName = fileName,
            fileSha256 = fileSha256,
            headers = sheet.headers,
            sampleRows = sheet.rows.take(5).map { it.cells },
            columnMapping = mapping,
            totalDataRows = sheet.rows.size,
            candidates = finalCandidates,
            issues = issues,
            categoryMappings = categoryGroups,
            expenseCount = expenses.size,
            incomeCount = incomes.size,
            totalExpenseMinor = totalExpenseMinor,
            totalIncomeMinor = totalIncomeMinor,
            netBalanceMinor = totalIncomeMinor - totalExpenseMinor,
            earliestEpochMs = finalCandidates.minOfOrNull { it.occurredAtEpochMs },
            latestEpochMs = finalCandidates.maxOfOrNull { it.occurredAtEpochMs },
            exactDuplicateCount = finalCandidates.count { it.duplicateStatus == DuplicateStatus.EXACT_DUPLICATE } + (qianji?.skipped ?: 0),
            suspectedDuplicateCount = finalCandidates.count { it.duplicateStatus == DuplicateStatus.SUSPECTED_DUPLICATE },
            isSameFilePreviouslyImported = isSameFilePreviouslyImported,
            internalFlows = qianji?.flows.orEmpty(),
            skippedFlows = qianji?.skipped ?: 0,
            accountNames = qianji?.accounts.orEmpty(),
            bookNames = qianji?.books.orEmpty()
        )
    }

    private fun resolveTransactionType(rawType: String, signedAmountMinor: Long): TransactionType? {
        val clean = rawType.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) {
            return if (signedAmountMinor < 0L) TransactionType.EXPENSE else TransactionType.INCOME
        }
        if (unsupportedSpecialTypes.any { clean.contains(it) }) {
            return null
        }
        return when {
            clean in setOf("借", "借方", "付", "付款", "支", "支出") || clean == "expense" || clean == "out" -> TransactionType.EXPENSE
            clean in setOf("贷", "贷方", "收", "收款", "收入") || clean == "income" || clean == "in" -> TransactionType.INCOME
            else -> null
        }
    }

    private fun parseBooleanFlag(raw: String?, defaultVal: Boolean): Boolean {
        val clean = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when (clean) {
            "否", "false", "0", "n", "no" -> false
            "是", "true", "1", "y", "yes", "-", "" -> defaultVal
            else -> defaultVal
        }
    }

    internal fun parseYuanSignedToMinor(raw: String, excelPayment: Boolean = false): Long? {
        val clean = raw.trim()
            .replace(",", "")
            .replace("￥", "")
            .replace("¥", "")
            .replace(" ", "")
        if (clean.isEmpty()) return null
        return runCatching {
            val bd = BigDecimal(clean)
            if (bd.scale() !in -20..32 || bd.precision() > 40) return null
            // Some XLSX writers serialize 8.88 as 8.880000000000001. Accept at most one
            // floating-point step from an exact cent, with an absolute upper bound.
            val cents = bd.setScale(2, java.math.RoundingMode.HALF_UP)
            val error = bd.subtract(cents).abs()
            if (error.signum() != 0 && (!excelPayment || error > BigDecimal("0.000000001") ||
                    error > BigDecimal.valueOf(Math.ulp(cents.toDouble())))) return null
            cents.movePointRight(2).longValueExact()
        }.getOrNull()
    }

    internal fun parseEpochMs(raw: String, zoneId: ZoneId): Long? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        for (fmt in dateTimeFormatters) {
            val ldt = runCatching { LocalDateTime.parse(clean, fmt) }.getOrNull()
            if (ldt != null) return ldt.atZone(zoneId).toInstant().toEpochMilli()
        }
        for (fmt in dateOnlyFormatters) {
            val ld = runCatching { LocalDate.parse(clean, fmt) }.getOrNull()
            if (ld != null) return ld.atStartOfDay(zoneId).toInstant().toEpochMilli()
        }
        val iso = runCatching { LocalDateTime.parse(clean) }.getOrNull()
        if (iso != null) return iso.atZone(zoneId).toInstant().toEpochMilli()

        // Excel 序列日期兼容（以 1899-12-30 为基准，毫秒四舍五入防止浮点截断偏差）
        val serial = clean.toDoubleOrNull()
        if (serial != null && serial in 20000.0..80000.0) {
            val days = serial.toLong()
            val millis = kotlin.math.round((serial - days) * 86_400_000.0).toLong()
            val dt = LocalDate.of(1899, 12, 30).plusDays(days).atStartOfDay().plusNanos(millis * 1_000_000L)
            return dt.atZone(zoneId).toInstant().toEpochMilli()
        }
        return null
    }

    internal fun buildDbMatchKey(
        type: TransactionType,
        amountMinor: Long,
        occurredAtEpochMs: Long,
        note: String
    ): String = sha256Hex("${type.name}|$amountMinor|$occurredAtEpochMs|${norm(note)}".toByteArray())

    private fun norm(raw: String?): String = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()

    private val hexDigits = "0123456789abcdef".toCharArray()

    internal fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return bytesToHex(digest)
    }

    internal fun bytesToHex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val b = bytes[i].toInt() and 0xFF
            out[i * 2] = hexDigits[b ushr 4]
            out[i * 2 + 1] = hexDigits[b and 0x0F]
        }
        return String(out)
    }
}
