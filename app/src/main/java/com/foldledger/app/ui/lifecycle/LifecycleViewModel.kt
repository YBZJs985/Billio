package com.foldledger.app.ui.lifecycle

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.foldledger.app.core.data.lifecycle.*
import com.foldledger.app.core.database.dao.LifecycleBill
import com.foldledger.app.core.database.entity.LifecycleItemEntity
import com.foldledger.app.core.database.entity.LifecycleLinkEntity
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal enum class ItemFilter(val label: String) { ALL("全部"), ACTIVE("持有中"), CLOSED("已结束"), CHECK("待核对") }
internal enum class ItemSort(val label: String) { RECENT("最近购入"), DAYS("持有最久"), GROSS("累计投入最高"), DAILY("日均成本最高") }
internal enum class LifecyclePanel { NEW, IMPORT, EDITOR, CHOICES, PICK_BILL, ALLOCATION, MANAGE_LINK, END, UNLINK, REOPEN, DISCARD }
internal enum class LifecycleChoice { CATEGORY, STATUS, FILTER_CATEGORY, SORT, RANK, COST, END_TYPE }
internal enum class BillPurpose { CREATE, PURCHASE, ATTACH, SALE }

internal data class ItemDraft(val item: LifecycleItemEntity, val editing: Boolean = false, val hasPhoto: Boolean = false,
    val allocation: LifecycleAllocation? = null, val photo: LifecyclePhotoChange = LifecyclePhotoChange.Keep, val dirty: Boolean = false)
internal data class EndDraft(val record: LifecycleRecord, val kind: ItemEnd, val date: Long, val noProceeds: Boolean,
    val sale: LifecycleAllocation? = null, val detachSales: Boolean = false)
internal data class AllocationDraft(val id: String, val bill: LifecycleBill, val purpose: BillPurpose, val available: Long,
    val amount: String, val kind: ItemCost, val editing: Boolean = false, val confirmedInterest: Boolean = false,
    val fromPicker: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
internal class LifecycleViewModel(private val repository: LifecycleRepository) : ViewModel() {
    private val clock = MutableStateFlow(currentDay())
    val state = clock.flatMapLatest { (day, zone) -> repository.observe(day, zone) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0), null as LifecycleSnapshot?)
    val purchaseRecommendations = repository.observePurchaseRecommendations()
    private fun currentDay(): Pair<LocalDate, ZoneId> = ZoneId.systemDefault().let { LocalDate.now(it) to it }
    fun refreshDay() { clock.value = currentDay() }
    val today get() = clock.value.first.toEpochDay()

    var selectedId by mutableStateOf<String?>(null)
    var showDetail by mutableStateOf(false)
    var filter by mutableStateOf(ItemFilter.ALL)
    var categoryFilter by mutableStateOf<ItemCategory?>(null)
    var sort by mutableStateOf(ItemSort.RECENT)
    var rank by mutableStateOf(ItemSort.DAYS)
    var linkedTab by mutableStateOf(false)
    var panel by mutableStateOf<LifecyclePanel?>(null)
        private set
    var choice by mutableStateOf(LifecycleChoice.SORT)
        private set
    private var returnPanel: LifecyclePanel? = null
    var editor by mutableStateOf<ItemDraft?>(null)
        private set
    var end by mutableStateOf<EndDraft?>(null)
        private set
    var allocation by mutableStateOf<AllocationDraft?>(null)
        private set
    var managing by mutableStateOf<LifecycleLink?>(null)
        private set
    var purpose by mutableStateOf(BillPurpose.CREATE)
        private set
    var record by mutableStateOf<LifecycleRecord?>(null)
        private set
    var search by mutableStateOf("")
        private set
    var bills by mutableStateOf<List<LifecycleBill>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var moreBills by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var readingPhoto by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var waitingForEntry by mutableStateOf(false)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var undo by mutableStateOf<LifecycleLinkEntity?>(null)
        private set
    private var nextBills: LifecycleBillCursor? = null
    private var searchJob: Job? = null
    private var photoJob: Job? = null
    private var searchGeneration = 0
    private var photoGeneration = 0

    fun photo(id: String) = repository.photo(id)
    fun select(id: String) { selectedId = id; showDetail = true; linkedTab = false }
    fun clearFilters() { filter = ItemFilter.ALL; categoryFilter = null }
    fun openNew() { error = null; editor = null; panel = LifecyclePanel.NEW }
    var preview by mutableStateOf<ItemPreview?>(null)
        private set
    var locked by mutableStateOf(false)
        private set
    private var importUri: Uri? = null

    fun openImport() {
        error = null
        panel = LifecyclePanel.IMPORT
    }

    fun readArchive(context: android.content.Context, uri: Uri? = importUri, password: String = "") {
        if (uri == null || busy) return
        // A new selection must never inherit a previous archive's password prompt.
        locked = password.isNotEmpty() && uri == importUri
        importUri = uri
        preview = null
        perform {
            try {
                preview = withContext(Dispatchers.IO) {
                    val temp = java.io.File.createTempFile("objects-", ".ias", context.cacheDir)
                    val secret = password.toCharArray()
                    try {
                        requireNotNull(context.contentResolver.openInputStream(uri)) { "无法打开文件" }.use { stream ->
                            temp.outputStream().use { output ->
                                val buf = ByteArray(8192)
                                var total = 0L
                                while (true) {
                                    val count = stream.read(buf)
                                    if (count < 0) break
                                    total += count
                                    require(total <= YoushuArchive.MAX_FILE) { "请选择 32 MB 以内的备份" }
                                    output.write(buf, 0, count)
                                }
                            }
                        }
                        repository.preview(YoushuArchive.preview(temp, secret, ::compressImportPhoto))
                    } finally {
                        secret.fill(0.toChar())
                        temp.delete()
                    }
                }
                locked = false
                importUri = null
            } catch (_: ArchiveLocked) {
                locked = true
            } catch (_: java.io.IOException) {
                error = if (password.isNotEmpty()) "无法解密，请核对文件和备份密码" else "无法读取，请检查备份文件"
            } catch (_: kotlinx.serialization.SerializationException) {
                error = "无法识别物品数据，请检查文件格式"
            }
        }
    }

    fun importSelection(selection: Set<String>) {
        val data = preview ?: return
        perform {
            val count = repository.importItems(data.copy(rows = data.rows.filter { it.item.id in selection }))
            clearFilters()
            preview = null
            panel = null
            report("已导入 " + count + " 件物品")
        }
    }

    fun edit(existing: LifecycleRecord? = null) {
        photoJob?.cancel()
        photoGeneration++
        readingPhoto = false
        val item = existing?.item ?: LifecycleItemEntity(UUID.randomUUID().toString(), "", ItemCategory.OTHER.key, ItemCategory.OTHER.icon, today, false)
        editor = ItemDraft(item, existing != null, existing?.hasPhoto == true)
        record = existing
        error = null
        panel = LifecyclePanel.EDITOR
    }
    fun updateItem(transform: (LifecycleItemEntity) -> LifecycleItemEntity) {
        editor = editor?.let { it.copy(item = transform(it.item), dirty = true) }
        error = null
    }
    fun removePurchase() { editor = editor?.copy(allocation = null, dirty = true) }

    fun selectChoice(value: LifecycleChoice) {
        returnPanel = panel
        choice = value
        panel = LifecyclePanel.CHOICES
    }
    fun finishChoice() { panel = returnPanel; error = null }
    fun chooseCategory(value: ItemCategory) {
        if (choice == LifecycleChoice.CATEGORY) updateItem {
            val useDefault = it.icon == ItemCategory.from(it.category).icon
            it.copy(category = value.key, icon = if (useDefault) value.icon else it.icon)
        }
        else categoryFilter = value
        finishChoice()
    }

    fun photoPicked(resolver: ContentResolver, uri: Uri) {
        val draftId = editor?.item?.id ?: return
        photoJob?.cancel()
        val generation = ++photoGeneration
        readingPhoto = true
        error = null
        photoJob = viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { compressPhoto(resolver, uri) }
                if (editor?.item?.id == draftId && generation == photoGeneration) editor = editor?.copy(photo = LifecyclePhotoChange.Replace(bytes), dirty = true)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (editor?.item?.id == draftId && generation == photoGeneration) error = "无法读取照片，请换一张" }
            finally { if (generation == photoGeneration) readingPhoto = false }
        }
    }
    fun removePhoto() {
        photoJob?.cancel()
        photoGeneration++
        readingPhoto = false
        editor = editor?.copy(photo = LifecyclePhotoChange.Remove, dirty = true)
    }

    fun saveEditor() {
        val draft = editor ?: return
        if (readingPhoto) return
        perform {
            val milestone = repository.saveItem(draft.item, draft.editing, draft.allocation, draft.photo)
            select(draft.item.id)
            report(if (draft.editing) "物品已更新" else "物品已添加", milestone = milestone)
            panel = null
        }
    }

    fun openBills(target: BillPurpose, record: LifecycleRecord? = null) {
        if (record != null) this.record = record
        purpose = target
        error = null
        panel = LifecyclePanel.PICK_BILL
        updateSearch("", immediate = true)
    }
    fun updateSearch(value: String, immediate: Boolean = false) {
        search = value.take(100)
        bills = emptyList()
        nextBills = null
        moreBills = false
        queryBills(reset = true, wait = !immediate)
    }
    fun loadMore() { if (moreBills && !searching) queryBills(reset = false, wait = false) }
    private fun queryBills(reset: Boolean, wait: Boolean) {
        searchJob?.cancel()
        val generation = ++searchGeneration
        val billType = if (purpose == BillPurpose.SALE) TransactionType.INCOME else TransactionType.EXPENSE
        val minDay = if (purpose == BillPurpose.SALE) end?.date else null
        val exclude = if (purpose == BillPurpose.ATTACH || purpose == BillPurpose.SALE && end?.detachSales != true) record?.item?.id else null
        val term = search
        searching = true
        searchJob = viewModelScope.launch {
            try {
                if (wait) delay(180)
                val page = repository.search(billType, term, if (reset) null else nextBills, minDay, exclude)
                bills = if (reset) page.rows else bills + page.rows
                nextBills = page.next
                moreBills = page.next != null
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error = "账单读取失败，请重试" }
            finally { if (generation == searchGeneration) searching = false }
        }
    }

    fun chooseBill(bill: LifecycleBill, from: BillPurpose = purpose, previous: LifecycleLinkEntity? = null) = perform {
        val used = repository.available(bill, previous?.id)
        val suggested = when {
            from == BillPurpose.SALE || previous?.kind == ItemCost.SALE.key -> ItemCost.SALE
            from == BillPurpose.CREATE || from == BillPurpose.PURCHASE -> ItemCost.PURCHASE
            previous != null -> ItemCost.entries.firstOrNull { it.key == previous.kind } ?: ItemCost.CARE
            bill.isPrincipalPayment -> ItemCost.INTEREST
            else -> ItemCost.CARE
        }
        allocation = AllocationDraft(previous?.id ?: UUID.randomUUID().toString(), bill, from, used,
            if (bill.isPrincipalPayment && previous == null || used == 0L && previous == null) ""
            else MoneyFormatter.formatEdit(previous?.amountMinor ?: used), suggested, previous != null,
            previous?.kind == ItemCost.INTEREST.key, fromPicker = panel == LifecyclePanel.PICK_BILL)
        panel = LifecyclePanel.ALLOCATION
    }
    fun updateAllocation(transform: (AllocationDraft) -> AllocationDraft) { allocation = allocation?.let(transform); error = null }
    fun saveAllocation() {
        val draft = allocation ?: return
        val amount = MoneyFormatter.parseYuanToMinorOrNull(draft.amount)
        if (amount == null || amount <= 0L || amount > draft.available) {
            error = "请输入有效金额，且不超过可分摊额度"
            return
        }
        if (draft.kind == ItemCost.INTEREST && !draft.confirmedInterest) { error = "请确认金额只包含利息"; return }
        val link = LifecycleAllocation(draft.id, draft.bill, draft.kind, amount)
        when (draft.purpose) {
            BillPurpose.CREATE -> {
                edit()
                val bill = draft.bill
                val date = LifecycleEngine(today, clock.value.second).day(bill.transaction)
                editor = editor?.let { it.copy(item = it.item.copy(name = bill.title.take(60), acquiredDay = date), allocation = link, dirty = true) }
            }
            BillPurpose.PURCHASE -> { editor = editor?.copy(allocation = link, dirty = true); panel = LifecyclePanel.EDITOR }
            BillPurpose.SALE -> { end = end?.copy(sale = link, noProceeds = false); panel = LifecyclePanel.END }
            BillPurpose.ATTACH -> perform {
                val item = requireNotNull(record)
                val milestone = repository.link(item.item.id, link, draft.editing)
                linkedTab = true
                report(if (draft.editing) "分摊已更新" else "账单已关联", milestone = milestone)
                panel = null
            }
        }
    }

    fun fromBill(id: Long) = perform {
        val bill = requireNotNull(repository.bill(id)) { "找不到这笔账单" }
        require(bill.transaction.type == TransactionType.EXPENSE && !bill.transaction.isDeleted && !bill.isPrincipalPayment &&
            repository.available(bill) > 0) { "这笔账单没有可用于建档的购入金额" }
        val amount = repository.available(bill)
        purpose = BillPurpose.CREATE
        allocation = AllocationDraft(UUID.randomUUID().toString(), bill, BillPurpose.CREATE, amount,
            MoneyFormatter.formatEdit(amount), ItemCost.PURCHASE)
        panel = LifecyclePanel.ALLOCATION
    }
    fun beginQuickEntry() { waitingForEntry = true; panel = null }
    fun returnFromQuickEntry(id: Long?) {
        if (!waitingForEntry) return
        waitingForEntry = false
        panel = LifecyclePanel.EDITOR
        if (id != null) perform {
            val bill = requireNotNull(repository.bill(id)) { "已保存，暂时无法读取新账单" }
            if (bill.transaction.type != TransactionType.EXPENSE || bill.isPrincipalPayment) {
                error = "已保存账单，请选一笔购入支出关联"
                return@perform
            }
            val amount = repository.available(bill)
            purpose = BillPurpose.PURCHASE
            allocation = AllocationDraft(UUID.randomUUID().toString(), bill, BillPurpose.PURCHASE, amount,
                MoneyFormatter.formatEdit(amount), ItemCost.PURCHASE)
            panel = LifecyclePanel.ALLOCATION
        }
    }

    fun manage(record: LifecycleRecord, link: LifecycleLink) { this.record = record; managing = link; panel = LifecyclePanel.MANAGE_LINK }
    fun requestUnlink() { panel = LifecyclePanel.UNLINK }
    fun unlink() {
        val source = managing?.source ?: return
        perform { repository.unlink(source); panel = null; report("已解除关联", source) }
    }
    fun restoreLink() {
        val source = undo ?: return
        perform { repository.restoreLink(source); report("关联已恢复") }
    }
    fun clearNotice() { notice = null; undo = null }

    fun openEnd(record: LifecycleRecord) {
        this.record = record
        val current = ItemEnd.entries.firstOrNull { it.key == record.item.endKind } ?: ItemEnd.SALE
        end = EndDraft(record, current, record.item.endDay ?: today, record.item.noProceeds)
        panel = LifecyclePanel.END
        error = null
    }
    fun updateEnd(transform: (EndDraft) -> EndDraft) { end = end?.let(transform); error = null }
    fun saveEnd() {
        val draft = end ?: return
        perform {
            repository.end(draft.record.item.id, draft.kind, draft.date, draft.noProceeds, draft.sale, draft.detachSales)
            report(if (draft.record.active) "持有周期已结束" else "结算已更新")
            linkedTab = false
            panel = null
        }
    }
    fun requestReopen(record: LifecycleRecord) { this.record = record; panel = LifecyclePanel.REOPEN }
    fun reopen() = perform { repository.reopen(requireNotNull(record).item.id); panel = null; report("已恢复持有") }

    fun dismiss() {
        if (busy) return
        error = null
        panel = when (panel) {
            LifecyclePanel.IMPORT -> {
                importUri = null
                locked = false
                preview = null
                null
            }
            LifecyclePanel.EDITOR -> if (editor?.dirty == true) LifecyclePanel.DISCARD else null
            LifecyclePanel.DISCARD -> LifecyclePanel.EDITOR
            LifecyclePanel.CHOICES -> returnPanel
            LifecyclePanel.PICK_BILL -> backFromBills()
            LifecyclePanel.ALLOCATION -> when {
                allocation?.editing == true -> LifecyclePanel.MANAGE_LINK
                allocation?.fromPicker == true -> LifecyclePanel.PICK_BILL
                else -> backFromBills()
            }
            LifecyclePanel.UNLINK -> LifecyclePanel.MANAGE_LINK
            else -> null
        }
    }
    private fun backFromBills(): LifecyclePanel? = when (purpose) {
        BillPurpose.PURCHASE -> LifecyclePanel.EDITOR
        BillPurpose.SALE -> LifecyclePanel.END
        else -> null
    }
    fun discard() { photoJob?.cancel(); photoGeneration++; readingPhoto = false; editor = null; panel = null; error = null }

    private fun report(message: String, link: LifecycleLinkEntity? = null, milestone: String? = null) {
        undo = link
        notice = listOfNotNull(message, milestone).joinToString(" · ")
    }
    private fun perform(task: suspend () -> Unit) {
        if (busy) return
        error = null
        busy = true
        viewModelScope.launch {
            try { task() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (ex: IllegalArgumentException) {
                if (panel == null) report(ex.message ?: "操作失败，请重试") else error = ex.message ?: "操作失败，请重试"
            } catch (_: Exception) {
                if (panel == null) report("操作失败，请重试") else error = "操作失败，请重试"
            } finally { busy = false }
        }
    }
}

private fun compressPhoto(resolver: ContentResolver, uri: Uri): ByteArray {
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val scale = minOf(1.0, 640.0 / maxOf(info.size.width, info.size.height))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1280) sample *= 2
        val decoded = requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) })
        val scale = minOf(1.0, 640.0 / maxOf(decoded.width, decoded.height))
        Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
            .also { if (it !== decoded) decoded.recycle() }
    }
    return encodePhoto(bitmap)
}

internal fun compressImportPhoto(bytes: ByteArray): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val dimension = maxOf(bounds.outWidth, bounds.outHeight)
    require(minOf(bounds.outWidth, bounds.outHeight) > 0 && dimension <= 16384)
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (dimension / inSampleSize > 1280) inSampleSize *= 2
    }
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
    val scale = minOf(1.0, 640.0 / maxOf(bitmap.width, bitmap.height))
    val scaled = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
        (bitmap.height * scale).toInt().coerceAtLeast(1), true)
    if (bitmap !== scaled) bitmap.recycle()
    return encodePhoto(scaled)
}

private fun encodePhoto(bitmap: Bitmap): ByteArray {
    return try {
        val buffer = ByteArrayOutputStream()
        if (bitmap.hasAlpha()) {
            // Preserve cutouts. A transparent background turns black in JPEG.
            for (cap in listOf(640, 440, 320, 224)) {
                val scale = minOf(1.0, cap.toDouble() / maxOf(bitmap.width, bitmap.height))
                val image = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1), true)
                try {
                    buffer.reset()
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, buffer))
                    if (buffer.size() in 1..LIFECYCLE_PHOTO_LIMIT) return buffer.toByteArray()
                } finally {
                    if (image !== bitmap) image.recycle()
                }
            }
            throw IllegalArgumentException("照片体积过大")
        }
        for (quality in listOf(82, 67, 49)) {
            buffer.reset()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, buffer))
            if (buffer.size() in 1..LIFECYCLE_PHOTO_LIMIT) return buffer.toByteArray()
        }
        throw IllegalArgumentException("照片体积过大")
    } finally { bitmap.recycle() }
}
