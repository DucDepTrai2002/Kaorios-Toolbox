package com.kousei.kaorios.payload.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kousei.kaorios.payload.model.ArchiveInfo
import com.kousei.kaorios.payload.model.PartitionInfo
import com.kousei.kaorios.payload.model.Payload
import com.kousei.kaorios.payload.PayloadDumperContext
import com.kousei.kaorios.payload.PayloadDumperNotificationBridge
import com.kousei.kaorios.payload.utils.PayloadUtil
import com.kousei.kaorios.payload.utils.PreferencesUtil
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

class PayloadDumperViewModel : ViewModel() {

    private val activePayloadJobs = CopyOnWriteArrayList<Job>()

    /**
     * Each session source has a mutable cursor, so the UI runs one parse/dump job at a time.
     * Starting a new job cancels the previous one before it uses the active session.
     */
    fun registerPayloadJob(job: Job) {
        activePayloadJobs.toList()
            .filter { it !== job }
            .forEach { it.cancel() }
        activePayloadJobs.clear()
        activePayloadJobs.add(job)
        job.invokeOnCompletion { activePayloadJobs.remove(job) }
    }

    private var activeSession: com.kousei.kaorios.payload.session.PayloadSession? = null

    fun setSession(session: com.kousei.kaorios.payload.session.PayloadSession) {
        activeSession?.close()
        activeSession = session
        session.payload?.let { initPayloadDumper(it) }
    }

    fun getActiveSession(): com.kousei.kaorios.payload.session.PayloadSession? = activeSession

    /** Hủy mọi parse/dump đang chạy (nút Clear trên Payload Dumper). */
    fun cancelAllPayloadWork() {
        activeSession?.cancellationToken?.cancel()
        activePayloadJobs.toList().forEach { it.cancel() }
    }

    /**
     * Tăng mỗi lần cần xóa ô đường dẫn/URL trên UI (Clear hoặc hủy từ thông báo).
     */
    private val _pathOrUrlClearGeneration = MutableStateFlow(0L)
    val pathOrUrlClearGeneration: StateFlow<Long> = _pathOrUrlClearGeneration.asStateFlow()

    /** Giống icon Clear: hủy job, prefs path/url, RAF, xóa session đã parse. */
    fun clearFullSession() {
        cancelAllPayloadWork()
        activeSession?.close()
        activeSession = null
        val ctx = PayloadDumperContext.requireContext()
        PreferencesUtil(ctx).apply {
            perfRemove("pathOrUrl")
            perfRemove("url")
        }
        clearParsedSession()
        _pathOrUrlClearGeneration.update { it + 1 }
    }

    private val _partitionInfoList = MutableStateFlow<List<PartitionInfo>>(emptyList())
    /** Danh sách partition đầy đủ (dùng cho batch dump / trạng thái thật). */
    val partitionInfoList: StateFlow<List<PartitionInfo>> = _partitionInfoList.asStateFlow()
    private val _cachePartitionInfoList = MutableStateFlow<List<PartitionInfo>>(emptyList())
    val cachePartitionInfoList: StateFlow<List<PartitionInfo>> = _cachePartitionInfoList

    /** Partition được chọn để trích xuất hàng loạt (chỉ hàng đang hiện nút Dump). */
    private val _selectedForBatchDump = MutableStateFlow<Set<String>>(emptySet())
    val selectedForBatchDump: StateFlow<Set<String>> = _selectedForBatchDump.asStateFlow()

    fun setBatchDumpSelected(partitionName: String, selected: Boolean) {
        _selectedForBatchDump.value =
            if (selected) _selectedForBatchDump.value + partitionName
            else _selectedForBatchDump.value - partitionName
    }

    fun clearBatchDumpSelection() {
        _selectedForBatchDump.value = emptySet()
    }
    private var _archiveInfo = MutableStateFlow<ArchiveInfo?>(null)
    val archiveInfo: StateFlow<ArchiveInfo?> = _archiveInfo
    private var _payload = MutableStateFlow<Payload?>(null)
    val payload: StateFlow<Payload?> = _payload
    private val _search = MutableStateFlow("")
    val search: StateFlow<String> = _search

    /** Đường dẫn tuyệt đối tới file .img sau dump thành công (theo partition). */
    private val _dumpedImagePaths = MutableStateFlow<Map<String, String>>(emptyMap())
    val dumpedImagePaths: StateFlow<Map<String, String>> = _dumpedImagePaths

    fun setDumpedImagePath(partitionName: String, absolutePath: String) {
        _dumpedImagePaths.value = _dumpedImagePaths.value + (partitionName to absolutePath)
    }

    fun initPayloadDumper(payload: Payload) {
        viewModelScope.launch {
            _selectedForBatchDump.value = emptySet()
            _payload.value = payload
            _archiveInfo.value = ArchiveInfo(
                payload.fileName,
                payload.archiveSize,
                payload.deltaArchiveManifest.securityPatchLevel
            )
            _partitionInfoList.value = PayloadUtil.getPartitionInfoList(payload)
            _cachePartitionInfoList.value = _partitionInfoList.value
        }
    }

    fun updateProgress(partitionName: String, progress: Float) {
        _partitionInfoList.value = _partitionInfoList.value.map {
            if (it.partitionName == partitionName) {
                it.copy(progress = progress)
            } else {
                it
            }
        }
    }

    fun updateDownloadState(partitionName: String, isDownloading: Boolean) {
        if (isDownloading) {
            _selectedForBatchDump.value = _selectedForBatchDump.value - partitionName
        }
        _partitionInfoList.value = _partitionInfoList.value.map {
            if (it.partitionName == partitionName) {
                it.copy(isDownloading = isDownloading)
            } else {
                it
            }
        }
    }

    fun updateSearch(partitionName: String) {
        _search.value = partitionName
    }

    /** Xóa payload đã phân tích, danh sách partition và ô tìm kiếm (giữ prefs User-Agent / thư mục lưu). */
    fun clearParsedSession() {
        _payload.value = null
        _archiveInfo.value = null
        _partitionInfoList.value = emptyList()
        _cachePartitionInfoList.value = emptyList()
        _search.value = ""
        _dumpedImagePaths.value = emptyMap()
        _selectedForBatchDump.value = emptySet()
    }

    private fun updateBySearch() {
        viewModelScope.launch {
            combine(_partitionInfoList, _search) { partitionList, search ->
                partitionList.filter {
                    if (search.isNotEmpty()) it.partitionName.contains(search, ignoreCase = true) else true
                }
            }.collect { filterList ->
                _cachePartitionInfoList.value = filterList
            }
        }
    }

    init {
        viewModelScope.launch {
            PayloadDumperNotificationBridge.clearSessionRequests.collect {
                clearFullSession()
            }
        }
        updateBySearch()
    }
}
