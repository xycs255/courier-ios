package com.courier.helper.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.courier.helper.recognize.ScanResult
import androidx.compose.foundation.Image
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import com.courier.helper.recognize.toScanResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.courier.helper.ResultKeys
import com.courier.helper.Routes
import com.courier.helper.data.CheckStatus
import com.courier.helper.data.Parcel
import com.courier.helper.logic.AddressParser
import com.courier.helper.logic.Dates
import com.courier.helper.logic.GeoPoint
import com.courier.helper.logic.Issue
import com.courier.helper.logic.Level
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.heightIn
import top.yukonga.miuix.kmp.basic.TextButton
import com.courier.helper.logic.VerifyInput
import com.courier.helper.logic.Verifier
import com.courier.helper.ui.theme.Amber
import com.courier.helper.ui.theme.Green
import com.courier.helper.ui.theme.Red
import com.courier.helper.ui.icons.CIcon
import com.courier.helper.ui.icons.Ic
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 这件面单从哪里来的：重拍、保存后继续时回到同一个入口 */
enum class LabelSource {
  BARCODE,
  OCR,
  UPLOAD,
}

sealed interface RegisterEvent {
  data class Toast(val msg: String) : RegisterEvent

  data object ScanNext : RegisterEvent

  data object Close : RegisterEvent
}

class RegisterViewModel(private val app: AppServices, private val handle: SavedStateHandle) : ViewModel() {
  private val dao = app.db.parcels()
  val editingId: Long = handle["id"] ?: 0L

  var waybillNo by mutableStateOf("")
  /** 没扫到条形码、从文字里认的运单号又没把握时记下它；快递员改过运单号后提示自动消失 */
  var waybillUnsure by mutableStateOf<String?>(null)
  var name by mutableStateOf("")
  var phone by mutableStateOf("")
  var address by mutableStateOf("")
    private set
  var remark by mutableStateOf("")
  var date by mutableStateOf(handle.get<String>("date")?.takeIf { it.isNotBlank() } ?: Dates.day(1))
  var point by mutableStateOf<GeoPoint?>(null)
    private set
  var reliable by mutableStateOf(false)
    private set
  var geoText by mutableStateOf("")
    private set
  var busy by mutableStateOf<String?>(null)
    private set
  var savedCount by mutableStateOf(0)
    private set
  var photoPath by mutableStateOf<String?>(null)
    private set
  var ocrLines by mutableStateOf<List<String>>(emptyList())
    private set
  /** 本次识别的文字框（与 ocrLines 对应，归一化坐标）；编辑旧记录时为空 */
  var ocrBoxes by mutableStateOf<List<FloatArray>>(emptyList())
    private set
  /** 点照片文字时填入的字段 */
  var target by mutableStateOf(LabelField.ADDRESS)
  var continuous by mutableStateOf(app.prefs.continuousScan)
    private set
  var autoSave by mutableStateOf(app.prefs.autoSave)
    private set
  /** 面单来源（扫码 / 拍面单 / 相册），手动录入为 null */
  var source by mutableStateOf<LabelSource?>(null)
    private set
  /** 位置是地图手动选的：之后改地址文字（如补门牌）不作废这个位置 */
  private var manualPoint = false
  /** 「去地图校正」回来后自动继续保存 */
  var saveAfterPick = false
  /** 定位失败（没信号、地图服务未配置）：询问是否先保存，稍后再定位 */
  var offerSaveUnlocated by mutableStateOf<String?>(null)

  private var original: Parcel? = null
  /** 同一时间只允许一次保存（连点保存、自动保存与手动保存撞在一起） */
  private val saveLock = kotlinx.coroutines.sync.Mutex()
  /** 协程里的意外异常提示出来，不让 APP 崩溃 */
  private val onError = kotlinx.coroutines.CoroutineExceptionHandler { _, e -> toast("出错了：${e.message ?: e::class.simpleName}") }
  /** 本次识别产生、尚未保存的照片，离开页面时删除 */
  private var unsavedPhoto: String? = null
  val events = Channel<RegisterEvent>(Channel.BUFFERED)

  init {
    if (handle.contains("f_waybill")) {
      // 进程被系统回收后回来（例如去别的 APP 复制地址）：恢复表单
      waybillNo = handle["f_waybill"] ?: ""
      name = handle["f_name"] ?: ""
      phone = handle["f_phone"] ?: ""
      address = handle["f_address"] ?: ""
      remark = handle["f_remark"] ?: ""
      date = handle["f_date"] ?: date
      point = handle.get<DoubleArray>("f_point")?.let { GeoPoint(it[0], it[1]) }
      reliable = handle["f_reliable"] ?: false
      geoText = handle["f_geo"] ?: ""
      photoPath = handle["f_photo"]
      unsavedPhoto = handle["f_unsaved"]
      ocrLines = handle.get<String>("f_lines")?.split("\n")?.filter { it.isNotEmpty() }.orEmpty()
      ocrBoxes = handle.get<FloatArray>("f_boxes")?.let { f -> List(f.size / 8) { i -> f.copyOfRange(i * 8, i * 8 + 8) } }.orEmpty()
      source = handle.get<String>("f_source")?.let { LabelSource.valueOf(it) }
      manualPoint = handle["f_manual"] ?: false
      if (editingId > 0) viewModelScope.launch(onError) { original = dao.get(editingId) }
    } else if (editingId > 0) {
      viewModelScope.launch(onError) {
        dao.get(editingId)?.let { p ->
          original = p
          waybillNo = p.waybillNo
          name = p.name
          phone = p.phone
          address = p.address
          remark = p.remark
          date = p.deliveryDate
          point = if (p.located) GeoPoint(p.lat!!, p.lng!!) else null
          reliable = p.geoReliable
          photoPath = p.photoPath
          ocrLines = p.ocrText?.lines()?.filter { it.isNotBlank() }.orEmpty()
        }
      }
    }
    viewModelScope.launch {
      androidx.compose.runtime.snapshotFlow {
            listOf(waybillNo, name, phone, address, remark, date, point, reliable, geoText, photoPath, ocrLines, ocrBoxes, source)
          }
          .collect {
            handle["f_waybill"] = waybillNo
            handle["f_name"] = name
            handle["f_phone"] = phone
            handle["f_address"] = address
            handle["f_remark"] = remark
            handle["f_date"] = date
            handle["f_point"] = point?.let { doubleArrayOf(it.lat, it.lng) }
            handle["f_reliable"] = reliable
            handle["f_geo"] = geoText
            handle["f_photo"] = photoPath
            handle["f_unsaved"] = unsavedPhoto
            handle["f_lines"] = ocrLines.joinToString("\n")
            handle["f_boxes"] = FloatArray(ocrBoxes.size * 8) { ocrBoxes[it / 8][it % 8] }
            handle["f_source"] = source?.name
            handle["f_manual"] = manualPoint
          }
    }
  }

  /** 表单里有没保存的内容（返回时需要确认） */
  val dirty: Boolean
    get() {
      val o = original
      return if (o == null) waybillNo.isNotBlank() || name.isNotBlank() || phone.isNotBlank() || address.isNotBlank() || photoPath != null
      else
          o.waybillNo != waybillNo || o.name != name || o.phone != phone || o.address != address || o.remark != remark ||
              o.deliveryDate != date || o.photoPath != photoPath || (o.lat != point?.lat || o.lng != point?.lng)
    }

  /** 放弃这件：删掉这次识别的照片，清空表单 */
  fun discard() {
    reviewReason = null
    unsavedPhoto?.let(::deletePhotoFile)
    unsavedPhoto = null
    photoPath = null
    ocrLines = emptyList()
    ocrBoxes = emptyList()
    waybillNo = ""
    waybillUnsure = null
    name = ""
    phone = ""
    remark = ""
    manualPoint = false
    updateAddress("")
  }

  private fun toast(msg: String) = events.trySend(RegisterEvent.Toast(msg))

  // ---------------- 常送地址库 ----------------

  /** 地址库里很像的地址（等快递员确认） */
  var addressMatch by mutableStateOf<com.courier.helper.logic.AddressBook.Match?>(null)
    private set

  /** 已按地址库自动纠正：原来识别出的地址（可撤销） */
  var addressFixedFrom by mutableStateOf<String?>(null)
    private set

  /** 连续扫码页判定要人工核对的原因（如「定位只到道路」），核对卡片上显示 */
  var reviewReason by mutableStateOf<String?>(null)
    private set

  /** 识别或粘贴得到地址后，和常送地址库比一比：形近字直接纠正，很像的提示确认 */
  private suspend fun checkAddressBook() {
    addressMatch = null
    addressFixedFrom = null
    val m = app.core.matchAddress(address) ?: return
    when (m.kind) {
      com.courier.helper.logic.AddressBook.Kind.EXACT -> {}
      com.courier.helper.logic.AddressBook.Kind.FIX -> {
        val orig = address
        updateAddress(m.address)
        addressFixedFrom = orig
      }
      else -> addressMatch = m
    }
  }

  /** 用地址库里的地址 */
  fun acceptAddressMatch() {
    val m = addressMatch ?: return
    addressMatch = null
    updateAddress(m.address)
    viewModelScope.launch(onError) { locateInternal(quiet = true) }
  }

  fun dismissAddressMatch() {
    addressMatch = null
  }

  /** 撤销自动纠正，恢复识别原文 */
  fun undoAddressFix() {
    val orig = addressFixedFrom ?: return
    addressFixedFrom = null
    updateAddress(orig)
    viewModelScope.launch(onError) { locateInternal(quiet = true) }
  }

  /** 快递员手动改地址：之前的纠正 / 提示作废 */
  fun editAddress(v: String) {
    addressMatch = null
    addressFixedFrom = null
    updateAddress(v)
  }

  fun updateAddress(v: String) {
    address = v
    if (manualPoint && v.isNotBlank()) {
      // 地图选的位置保留（多半只是补了楼栋门牌）
      geoText = "地图选点（地址已修改，位置不变）"
      return
    }
    // 地址改了，旧坐标作废
    manualPoint = false
    point = null
    reliable = false
    geoText = ""
  }

  fun updateContinuous(v: Boolean) {
    continuous = v
    app.prefs.continuousScan = v
  }

  fun updateAutoSave(v: Boolean) {
    autoSave = v
    app.prefs.autoSave = v
  }

  /** 保存前的即时核对（不含逆地理，完整核对在保存后台进行） */
  val precheck: List<Issue>
    get() =
        if (waybillNo.isBlank() && address.isBlank()) emptyList()
        else
            listOfNotNull(
                waybillUnsure?.takeIf { it == waybillNo }?.let { Issue(Level.WARN, "没扫到条形码，运单号有数字没认清，请核对（0 和 8 容易认混）") },
                addressMatch?.let {
                  Issue(
                      Level.WARN,
                      if (it.kind == com.courier.helper.logic.AddressBook.Kind.COMPLETE) "地址好像没认全，常送地址里有「${it.address}」"
                      else "地址和常送地址「${it.address}」很像，请确认")
                }) +
            Verifier.verify(
                VerifyInput(
                    waybillNo = waybillNo,
                    name = name,
                    phone = phone,
                    address = address,
                    point = point,
                    geoReliable = reliable,
                    ocrLines = ocrLines.ifEmpty { null },
                ))

  /** 扫码 / 拍照 / 上传 的识别结果 */
  fun onScan(b: ScanResult, fromBarcodeScan: Boolean) {
    viewModelScope.launch(onError) {
      b.mode?.let { m -> source = if (m == ScanMode.BARCODE.name) LabelSource.BARCODE else if (m == ScanMode.OCR.name) LabelSource.OCR else source }
      b.cloudError?.let { toast("$it，已改用本机识别") }
      val lines = b.lines
      val photo = b.photo
      val barcode = b.barcode
      val read = if (barcode == null) AddressParser.readWaybill(lines)?.let { if (b.waybillWeak) it.copy(sure = false) else it } else null
      val code = barcode ?: read?.code
      if (code != null) {
        val no = AddressParser.normalizeWaybill(code)
        val exist = dao.findByWaybill(no)
        if (exist != null && exist.id != editingId) {
          photo?.let(::deletePhotoFile)
          toast("运单 $no 已登记过（派送日 ${exist.deliveryDate}）")
          if (fromBarcodeScan && continuous && editingId == 0L) events.send(RegisterEvent.ScanNext)
          return@launch
        }
        waybillNo = no
        waybillUnsure = if (read != null && !read.sure) no else null
      }
      if (photo != null) {
        unsavedPhoto?.takeIf { it != photo }?.let(::deletePhotoFile)
        unsavedPhoto = photo
        photoPath = photo
      }
      ocrBoxes = b.boxes.takeIf { it.size == lines.size && it.all { box -> box.size == 8 } }.orEmpty()
      if (lines.isNotEmpty()) {
        ocrLines = lines
        val c = AddressParser.fromOcr(lines)
        // 新登记：整套覆盖；编辑：只补空白
        val fresh = editingId == 0L
        if (c.name.isNotBlank() && (fresh || name.isBlank())) name = c.name
        if (c.phone.isNotBlank() && (fresh || phone.isBlank())) phone = c.phone
        if (c.address.isNotBlank() && (fresh || address.isBlank())) updateAddress(c.address)
        if (c.remark.isNotBlank() && remark.isBlank()) remark = c.remark
        if (c.address.isBlank()) toast("没有识别到收件地址，请手动补充或重拍")
        if (fresh && c.address.isNotBlank() && b.geo == null) checkAddressBook()
      }
      // 连续扫码页已经定位过（只是不够准）：直接用，不在弱信号下再等一次
      val pre = b.geo
      if (pre != null && address.isNotBlank()) {
        point = GeoPoint(pre.first, pre.second)
        reliable = b.geoReliable
        geoText = b.geoText.orEmpty()
      } else if (address.isNotBlank() && point == null) locateInternal()
      // 点照片文字时默认填第一个空着的字段
      target =
          when {
            waybillNo.isBlank() -> LabelField.WAYBILL
            name.isBlank() -> LabelField.NAME
            phone.isBlank() -> LabelField.PHONE
            else -> LabelField.ADDRESS
          }
      // 一次录入：信息完整、预核对没有警告时自动保存并继续扫下一件
      val issues = precheck
      val clean = issues.none { it.level != Level.INFO } && name.isNotBlank()
      val review = b.review
      reviewReason = review
      if (review != null) {
        // 连续扫码页判定需要人工核对的件：不再自动保存
      } else if (fromBarcodeScan && editingId == 0L && continuous && autoSave && clean) {
        saveInternal(force = true)
      } else if (fromBarcodeScan && lines.isNotEmpty() && !clean) {
        toast("请查看下方「保存前核对」后保存")
      }
    }
  }

  /** 相册上传的面单图片（[image] 来自 PlatformViews.rememberImagePicker） */
  fun recognizePicked(image: String) {
    viewModelScope.launch(onError) {
      busy = "正在识别面单…"
      val scan = runCatching { app.recognizer.recognizePicked(image) }
      busy = null
      scan
          .onSuccess { s ->
            if (s.barcode == null && s.lines.isEmpty()) toast("这张图片里没有识别到面单信息")
            onScan(s.toScanResult(null), fromBarcodeScan = false)
            source = LabelSource.UPLOAD
          }
          .onFailure { toast("识别失败：${it.message}") }
    }
  }

  /** 点了照片上的第 [i] 行文字 */
  fun fillFromLine(i: Int) {
    val line = ocrLines.getOrNull(i) ?: return
    val v = LabelText.valueFor(target, line)
    when (target) {
      LabelField.WAYBILL -> waybillNo = AddressParser.normalizeWaybill(v)
      LabelField.NAME -> name = v
      LabelField.PHONE -> phone = v
      LabelField.ADDRESS -> {
        val removed = v.isNotBlank() && address.contains(v)
        updateAddress(LabelText.toggle(address, v))
        flash(LabelField.ADDRESS)
        toast(if (removed) "已从地址去掉「$v」" else "地址加上「$v」")
        return
      }
      LabelField.REMARK -> remark = LabelText.toggle(remark, v)
    }
    if (v.isNotBlank()) {
      flash(target)
      toast("${target.label}：$v")
      // 填好一栏自动换到下一个空着的（地址、备注要连点几行，不换）
      if (target == LabelField.WAYBILL || target == LabelField.NAME || target == LabelField.PHONE) {
        target =
            when {
              waybillNo.isBlank() -> LabelField.WAYBILL
              name.isBlank() -> LabelField.NAME
              phone.isBlank() -> LabelField.PHONE
              else -> LabelField.ADDRESS
            }
      }
    }
  }

  /** 刚被点照片填入的字段（底色闪一下） */
  var flashed by mutableStateOf<LabelField?>(null)
    private set
  private var flashJob: kotlinx.coroutines.Job? = null

  private fun flash(f: LabelField) {
    flashed = f
    flashJob?.cancel()
    flashJob = viewModelScope.launch {
      kotlinx.coroutines.delay(900)
      flashed = null
    }
  }

  /** 重拍：丢掉这次识别的照片和内容，回到原来的入口（扫码 / 拍面单 / 相册） */
  fun retake() {
    discard()
    events.trySend(RegisterEvent.ScanNext)
  }

  fun pasteFrom(text: String) {
    val c = AddressParser.parse(text)
    if (c.address.isBlank() && c.phone.isBlank()) {
      toast("剪贴板里没有识别到收件信息")
      return
    }
    if (c.name.isNotBlank()) name = c.name
    if (c.phone.isNotBlank()) phone = c.phone
    if (c.address.isNotBlank()) updateAddress(c.address)
    if (c.remark.isNotBlank() && remark.isBlank()) remark = c.remark
    if (c.address.isNotBlank()) viewModelScope.launch(onError) { checkAddressBook() }
  }

  fun onPicked(p: GeoPoint, addr: String) {
    point = p
    reliable = true
    manualPoint = true
    offerSaveUnlocated = null
    geoText = addr.ifBlank { "地图选点" }
    if (address.isBlank() && addr.isNotBlank()) address = addr
    if (saveAfterPick) {
      saveAfterPick = false
      save()
    }
  }

  /** 最近一次定位失败的原因 */
  private var locateError: String? = null

  private suspend fun locateInternal(quiet: Boolean = false): Boolean {
    locateError = null
    if (address.isBlank()) {
      toast("请先填写地址")
      return false
    }
    if (app.prefs.amapKey.isBlank()) {
      locateError = "地图服务还没配置"
      if (!quiet) toast("地图服务还没配置，暂时无法定位")
      return false
    }
    busy = "正在定位…"
    return try {
      val r = com.courier.helper.util.hardTimeout(15_000) { app.geo.locate(address.trim(), app.prefs.city) }
      point = r.point
      reliable = r.reliable
      manualPoint = false
      geoText = "${r.formatted}（${r.level}）"
      true
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
      locateError = "定位超时，可能信号不好"
      if (!quiet) toast(locateError!!)
      false
    } catch (e: Exception) {
      locateError = e.message ?: "定位失败"
      if (!quiet) toast(locateError!!)
      false
    } finally {
      busy = null
    }
  }

  fun locate() {
    if (busy != null) return
    viewModelScope.launch(onError) { locateInternal() }
  }

  /** 定位不了时先保存（不带坐标），之后联网时后台自动补定位 */
  fun saveUnlocated() {
    offerSaveUnlocated = null
    viewModelScope.launch(onError) {
      if (!saveLock.tryLock()) return@launch
      try {
        saveLocked(force = true, allowNoPoint = true)
      } catch (e: Exception) {
        if (!e.isUniqueViolation()) throw e
        toast("该运单号已登记")
      } finally {
        saveLock.unlock()
      }
    }
  }

  fun save() {
    viewModelScope.launch(onError) { saveInternal(force = false) }
  }

  var confirmUnreliable by mutableStateOf(false)

  fun saveAnyway() {
    confirmUnreliable = false
    viewModelScope.launch(onError) { saveInternal(force = true) }
  }

  private suspend fun saveInternal(force: Boolean) {
    if (!saveLock.tryLock()) return
    try {
      saveLocked(force)
    } catch (e: Exception) {
      if (!e.isUniqueViolation()) throw e
      toast("该运单号已登记")
    } finally {
      saveLock.unlock()
    }
  }

  private suspend fun saveLocked(force: Boolean, allowNoPoint: Boolean = false) {
    if (waybillNo.isBlank()) return toast("请扫描或填写运单号").let {}
    if (address.isBlank()) return toast("请填写地址").let {}
    if (point == null && !allowNoPoint && !locateInternal(quiet = true)) {
      offerSaveUnlocated = locateError ?: "定位失败"
      return
    }
    if (point != null && !reliable && !force) {
      confirmUnreliable = true
      return
    }
    val p = point
    val no = AddressParser.normalizeWaybill(waybillNo)
    val dup = dao.findByWaybill(no)
    if (dup != null && dup.id != editingId) return toast("该运单号已登记").let {}
    busy = "正在保存…"
    try {
      val base = original
      if (base != null) {
        dao.update(
            base.copy(
                waybillNo = no,
                name = name.trim(),
                phone = phone.trim(),
                address = address.trim(),
                remark = remark.trim(),
                deliveryDate = date,
                lat = p?.lat,
                lng = p?.lng,
                geoReliable = p != null && reliable,
                // 改了日期或位置，原来的派送顺序失效
                seq = if (base.deliveryDate == date && base.lat == p?.lat && base.lng == p?.lng) base.seq else null,
                photoPath = photoPath,
                ocrText = ocrLines.joinToString("\n").ifBlank { null },
                checkStatus = CheckStatus.PENDING,
            ))
        base.photoPath?.takeIf { it != photoPath }?.let(::deletePhotoFile)
        unsavedPhoto = null
        app.core.rememberAddress(address.trim(), p?.lat, p?.lng, p != null && reliable)
        app.core.verifyLater(base.id)
        toast(if (p == null) "已保存（未定位，联网后自动定位）" else "已保存，后台正在核对")
        events.send(RegisterEvent.Close)
      } else {
        val id =
            dao.insert(
                Parcel(
                    waybillNo = no,
                    name = name.trim(),
                    phone = phone.trim(),
                    address = address.trim(),
                    remark = remark.trim(),
                    deliveryDate = date,
                    lat = p?.lat,
                    lng = p?.lng,
                    geoReliable = p != null && reliable,
                    photoPath = photoPath,
                    ocrText = ocrLines.joinToString("\n").ifBlank { null },
                ))
        unsavedPhoto = null
        app.core.rememberAddress(address.trim(), p?.lat, p?.lng, p != null && reliable)
        app.core.verifyLater(id)
        savedCount++
        // 连续扫码里转来核对的件，计入扫码页的「本次已扫」
        if (source == LabelSource.BARCODE) dao.get(id)?.let { ScanSession.saved(it, reviewed = true) }
        waybillNo = ""
        name = ""
        phone = ""
        remark = ""
        photoPath = null
        ocrLines = emptyList()
        ocrBoxes = emptyList()
        manualPoint = false
        updateAddress("")
        toast(if (p == null) "已登记（未定位，联网后自动定位）" else "已登记 $savedCount 件，后台核对中")
        if (continuous) events.send(RegisterEvent.ScanNext)
      }
    } finally {
      busy = null
    }
  }

  override fun onCleared() {
    unsavedPhoto?.let(::deletePhotoFile)
  }
}

/** 派送日期可选范围：3 天前 ~ 6 天后（与首页日期选择一致） */
private val DATE_OFFSETS = (-3..6).toList()

@Composable
fun RegisterScreen(nav: NavController, entry: NavBackStackEntry, scan: Boolean = false, upload: Boolean = false) {
  val safe = rememberSafeNav(nav)
  val app = services()
  val pf = platform()
  val vm: RegisterViewModel =
      androidx.lifecycle.viewmodel.compose.viewModel(entry) { RegisterViewModel(app, createSavedStateHandle()) }
  val handle = entry.savedStateHandle
  val isNew = vm.editingId == 0L

  val fromDockUpload = isNew && upload
  var confirmLeave by remember { mutableStateOf(false) }
  fun tryBack() {
    if (vm.dirty && vm.busy != "正在保存…") confirmLeave = true else safe.back()
  }
  @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
  androidx.compose.ui.backhandler.BackHandler(enabled = vm.dirty) { tryBack() }

  val scanBarcode =
      rememberPermissionRunner(Permission.CAMERA, deniedMsg = "需要相机权限才能扫码") {
        safe.navigate(Routes.scan(ScanMode.BARCODE, if (isNew && vm.continuous) vm.date else ""))
      }
  val scanOcr =
      rememberPermissionRunner(Permission.CAMERA, deniedMsg = "需要相机权限才能识别面单") {
        safe.navigate(Routes.scan(ScanMode.OCR))
      }
  // 系统照片选择器：不需要存储权限
  val pickImage =
      platformViews().rememberImagePicker { image ->
        if (image != null) vm.recognizePicked(image)
        // 从首页「上传面单」进来却没选图片：直接回首页，不停在空白表单上
        else if (fromDockUpload && !vm.dirty && vm.savedCount == 0) safe.back()
      }

  // 后台预加载 OCR 模型（PP-OCRv6，首次约 1 秒），第一次识别不用等
  LaunchedEffect(Unit) {
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.recognizer.warmUp() }
  }
  // 从首页进入时自动打开扫码 / 相册
  LaunchedEffect(Unit) {
    if (isNew && handle.get<Boolean>("autoStarted") != true) {
      handle["autoStarted"] = true
      ScanSession.reset()
      when {
        scan -> scanBarcode()
        upload -> pickImage()
      }
    }
  }
  LaunchedEffect(handle) {
    handle.getStateFlow<String?>(ResultKeys.SCAN, null).collect { raw ->
      val it = ScanResult.parse(raw)
      if (raw != null) handle[ResultKeys.SCAN] = null
      if (it != null) {
        // 一次录入（扫码）才可能自动保存；拍面单只填表
        vm.onScan(it, fromBarcodeScan = it.mode == ScanMode.BARCODE.name)
      }
    }
  }
  LaunchedEffect(handle) {
    handle.getStateFlow<DoubleArray?>(ResultKeys.PICKED, null).collect {
      if (it != null) {
        vm.onPicked(GeoPoint(it[0], it[1]), handle.get<String>(ResultKeys.PICKED_ADDRESS).orEmpty())
        handle[ResultKeys.PICKED] = null
      }
    }
  }
  LaunchedEffect(vm) {
    vm.events.receiveAsFlow().collect { e ->
      when (e) {
        is RegisterEvent.Toast -> pf.toast(e.msg)
        RegisterEvent.ScanNext ->
            when (vm.source) {
              LabelSource.OCR -> scanOcr()
              LabelSource.UPLOAD -> pickImage()
              else -> scanBarcode()
            }
        RegisterEvent.Close -> safe.back()
      }
    }
  }

  // 刚识别了一张面单：显示核对卡片（照片 + 识别框）
  val confirming = isNew && vm.photoPath != null && vm.ocrBoxes.isNotEmpty()
  val focusTo = { f: LabelField -> Modifier.onFocusChanged { if (it.hasFocus) vm.target = f } }

  // 大屏核对：面单照片在左、字段在右（样稿 ㉙）
  val wideConfirm = confirming && widthClass() != WidthClass.COMPACT
  val photoPane = @Composable {
    val roles = LabelText.roles(vm.ocrLines, vm.waybillNo, vm.name, vm.phone, vm.address)
    Column(Modifier.padding(horizontal = if (wideConfirm) 0.dp else 12.dp, vertical = 6.dp)) {
      LabelPhoto(vm.photoPath!!, vm.ocrBoxes, roles, Modifier.fillMaxWidth()) { vm.fillFromLine(it) }
      LabelFieldChips(vm.target, { vm.target = it }, Modifier.padding(top = 10.dp))
    }
  }
  ListPage(
      title = if (confirming) "核对识别结果" else if (isNew) "登记快件" else "编辑快件",
      onBack = { tryBack() },
      side = if (wideConfirm) ({ Column(Modifier.verticalScroll(rememberScrollState())) { photoPane() } }) else null,
      barAboveKeyboard = true,
      bottomBar = {
        Column(Modifier.fillMaxWidth().barSurface().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
          if (vm.savedCount > 0) Caption("本次已登记 ${vm.savedCount} 件", Modifier.padding(bottom = 6.dp))
          // 为什么要人工核对、地址被纠正了：放在保存按钮上方，不用往下翻也看得到
          SaveNotices(vm, confirming)
          // 常送地址提示放在保存按钮上方：核对卡片很长，地址栏常在屏幕下面看不到
          androidx.compose.animation.AnimatedVisibility(
              vm.addressMatch != null,
              enter = androidx.compose.animation.expandVertically(Motion.standard()) + androidx.compose.animation.fadeIn(Motion.standard()),
              exit = androidx.compose.animation.shrinkVertically(Motion.standard()) + androidx.compose.animation.fadeOut(Motion.standard())) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .then(if (glassMode()) Modifier.glassSurface(GlassKind.LENS, 14.dp) else Modifier.tonePanel(Tone.INFO, RoundedCornerShape(12.dp)))
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                      Text(
                          "常送地址：${vm.addressMatch?.address.orEmpty()}",
                          fontSize = 13.sp,
                          color = if (glassMode()) toneInk(Tone.INFO) else tonePanelColors(Tone.INFO).fg,
                          maxLines = 1,
                          overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f))
                      Text(
                          "用这个",
                          fontSize = 14.sp,
                          fontWeight = FontWeight.Bold,
                          color = MiuixTheme.colorScheme.primary,
                          modifier = Modifier.touchTarget().clip(RoundedCornerShape(8.dp)).clickable { vm.acceptAddressMatch() }.padding(horizontal = 12.dp, vertical = 10.dp))
                    }
              }
          if (confirming) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              SecondaryButton("重拍", onClick = vm::retake, modifier = Modifier.width(104.dp), icon = Ic.Camera, enabled = vm.busy == null, height = 56.dp)
              PrimaryButton(
                  if (vm.busy != null) "${vm.busy}"
                  else if (!vm.continuous) "保存登记"
                  else
                      when (vm.source) {
                        LabelSource.OCR -> "保存，拍下一件"
                        LabelSource.UPLOAD -> "保存，选下一张"
                        else -> "保存，扫下一件"
                      },
                  onClick = vm::save,
                  modifier = Modifier.weight(1f),
                  icon = Ic.Check,
                  loading = vm.busy != null,
                  height = 56.dp)
            }
            return@Column
          }
          // 还差哪些必填项：写在按钮上方，比点了再弹提示直观
          val missing = com.courier.helper.logic.FieldCheck.missing(vm.waybillNo, vm.address)
          if (missing.isNotEmpty() && vm.busy == null && (vm.waybillNo.isNotBlank() || vm.address.isNotBlank() || vm.name.isNotBlank() || vm.phone.isNotBlank())) {
            Text(
                "还差：${missing.joinToString("、")}",
                fontSize = 13.sp,
                color = inkSoft(),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
          }
          PrimaryButton(
              if (vm.busy != null) "${vm.busy}" else if (isNew) "保存登记" else "保存修改",
              onClick = vm::save,
              modifier = Modifier.fillMaxWidth(),
              icon = Ic.Check,
              loading = vm.busy != null)
        }
      },
  ) {
    if (confirming && !wideConfirm) {
      item(key = "label-photo") { photoPane() }
    }
    // 核对卡片：要核对的问题紧跟在照片下面（以前在最底下，要翻两屏）
    if (confirming) precheckSection(vm)
    // 已经填了内容：快速录入收成一行小按钮，把表单和提示让到首屏
    val hasContent = vm.waybillNo.isNotBlank() || vm.name.isNotBlank() || vm.phone.isNotBlank() || vm.address.isNotBlank()
    if (isNew && !confirming && hasContent) {
      item(key = "quick-compact") {
        Row(Modifier.animateItem(fadeInSpec = androidx.compose.animation.core.tween(200), placementSpec = Motion.itemPlacement, fadeOutSpec = androidx.compose.animation.core.tween(140)).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          SecondaryButton("扫码", onClick = scanBarcode, modifier = Modifier.weight(1f), icon = Ic.Scan, height = 48.dp)
          SecondaryButton("拍面单", onClick = scanOcr, modifier = Modifier.weight(1f), icon = Ic.Camera, height = 48.dp)
          SecondaryButton("粘贴", onClick = { vm.pasteFrom(pf.clipboardText()) }, modifier = Modifier.weight(1f), icon = Ic.Paste, height = 48.dp)
        }
      }
    }
    if (isNew && !confirming && !hasContent) {
      section("快速录入", key = "quick", padded = true, animate = true) {
        BigEntryTile(Ic.Scan, "扫码录入", "对准面单条码，自动读出收件信息并定位", onClick = scanBarcode)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          EntryTile(Ic.Camera, "拍面单", "认地址", onClick = scanOcr, modifier = Modifier.weight(1f))
          EntryTile(Ic.Gallery, "相册上传", "选照片", onClick = pickImage, modifier = Modifier.weight(1f))
          EntryTile(Ic.Paste, "粘贴", "微信地址", onClick = { vm.pasteFrom(pf.clipboardText()) }, modifier = Modifier.weight(1f))
        }
        Caption("扫码：对准面单条码，自动读出收件人、电话、地址并定位；粘贴：读取剪贴板里的「姓名 电话 地址」", Modifier.padding(top = 10.dp))
      }
    }

    // 输入框：标题常驻、正在填的框主色粗边、出错红边 + 原因（样稿 ㉖）
    section("运单号", key = "waybill", padded = true, animate = true) {
      LabeledField(
          value = vm.waybillNo,
          onValueChange = { vm.waybillNo = it.trim() },
          label = "运单号",
          hint = "扫码或手动输入",
          // 单号是字母 + 数字：英文大写键盘、不联想；回车跳到下一栏
          keyboardOptions =
              KeyboardOptions(
                  keyboardType = KeyboardType.Ascii,
                  capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters,
                  autoCorrectEnabled = false,
                  imeAction = androidx.compose.ui.text.input.ImeAction.Next),
          highlight = vm.flashed == LabelField.WAYBILL,
          modifier = Modifier.fillMaxWidth().then(focusTo(LabelField.WAYBILL)),
          trailing = {
            IconButton(onClick = scanBarcode) { CIcon(Ic.Scan, "扫码", size = 24.dp, tint = MiuixTheme.colorScheme.onSurface, accent = MiuixTheme.colorScheme.primary) }
          })
    }

    section("收件信息", key = "recipient", animate = true) {
      Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LabeledField(
            vm.name,
            { vm.name = it },
            label = "收件人",
            hint = "姓名",
            keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
            highlight = vm.flashed == LabelField.NAME,
            modifier = Modifier.fillMaxWidth().then(focusTo(LabelField.NAME)))
        LabeledField(
            vm.phone,
            { vm.phone = it },
            label = "电话",
            hint = "分机写成 138xxxx-1234",
            error = com.courier.helper.logic.FieldCheck.phone(vm.phone),
            // 号码够长了还不对才边打边提示
            errorWhileTyping = vm.phone.count { it.isDigit() } >= 11,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = androidx.compose.ui.text.input.ImeAction.Next),
            highlight = vm.flashed == LabelField.PHONE,
            modifier = Modifier.fillMaxWidth().then(focusTo(LabelField.PHONE)))
        Column {
          LabeledField(
              vm.address,
              vm::editAddress,
              label = "详细地址",
              hint = "省市区 + 街道门牌，例：天河北路561号二层",
              singleLine = false,
              minLines = 2,
              keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
              highlight = vm.flashed == LabelField.ADDRESS,
              modifier = Modifier.fillMaxWidth().then(focusTo(LabelField.ADDRESS)))
          AddressBookHint(vm)
        }
        LabeledField(
            vm.remark,
            { vm.remark = it },
            label = "备注",
            optional = true,
            hint = "如：放门卫、到了打电话",
            keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            highlight = vm.flashed == LabelField.REMARK,
            modifier = Modifier.fillMaxWidth().then(focusTo(LabelField.REMARK)))
      }
      val (txt, color) =
          when {
            vm.point == null && vm.address.isBlank() -> "填写地址后自动定位" to MiuixTheme.colorScheme.onSurfaceVariantSummary
            vm.point == null -> "未定位（点右侧按钮定位或地图选点）" to toneInk(Tone.DANGER)
            vm.reliable -> "已定位" to toneInk(Tone.OK)
            else -> "定位可能不准" to toneInk(Tone.WARN)
          }
      BasicComponent(
          title = txt,
          titleColor = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = color),
          summary = vm.geoText.ifBlank { null },
          endActions = {
            IconButton(onClick = vm::locate, enabled = vm.busy == null) { CIcon(Ic.Locate, "解析定位", size = 24.dp, tint = MiuixTheme.colorScheme.onSurface, accent = MiuixTheme.colorScheme.primary) }
            IconButton(onClick = { safe.navigate(Routes.pick(vm.point?.lat, vm.point?.lng)) }) {
              CIcon(Ic.PickPoint, "地图选点", size = 24.dp, tint = MiuixTheme.colorScheme.onSurface, accent = MiuixTheme.colorScheme.primary)
            }
          })
      // 选项里总包含当前日期（编辑更早的快件时也显示正确）
      val days = (DATE_OFFSETS.map { Dates.day(it) } + vm.date).distinct().sorted()
      WindowDropdownPreference(
          items = days.map { d -> Dates.label(d).let { l -> if (l.contains('-')) d else "$l  $d" } },
          selectedIndex = days.indexOf(vm.date).coerceAtLeast(0),
          title = "派送日期",
          onSelectedIndexChange = { vm.date = days[it] })
    }

    if (!confirming) precheckSection(vm)

    if (!confirming) vm.photoPath?.let { path ->
      section("面单照片", key = "photo", padded = true, animate = true) {
        rememberPhoto(path, 1080)?.let {
          Image(it, "面单照片", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)))
        }
      }
    }
  }

  top.yukonga.miuix.kmp.window.WindowDialog(
      show = vm.confirmUnreliable,
      title = "定位可能不准",
      summary = "解析到：${vm.geoText}\n精度只到道路或区域级别，建议用地图选点校正。",
      onDismissRequest = { vm.confirmUnreliable = false }) {
        Row {
          top.yukonga.miuix.kmp.basic.TextButton(
              text = "去地图校正",
              onClick = {
                vm.confirmUnreliable = false
                vm.saveAfterPick = true
                safe.navigate(Routes.pick(vm.point?.lat, vm.point?.lng))
              },
              modifier = Modifier.weight(1f))
          androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
          top.yukonga.miuix.kmp.basic.TextButton(
              text = "仍然保存",
              onClick = vm::saveAnyway,
              modifier = Modifier.weight(1f),
              colors = ButtonDefaults.textButtonColorsPrimary())
        }
      }

  // 定位不了（没信号、地图服务未配置）：可以先保存
  top.yukonga.miuix.kmp.window.WindowDialog(
      show = vm.offerSaveUnlocated != null,
      title = "暂时无法定位",
      summary = "${vm.offerSaveUnlocated}。\n可以先保存，联网后会自动补上定位；也可以在地图上手动选点。",
      onDismissRequest = { vm.offerSaveUnlocated = null }) {
        Row {
          top.yukonga.miuix.kmp.basic.TextButton(
              text = "地图选点",
              onClick = {
                vm.offerSaveUnlocated = null
                vm.saveAfterPick = true
                safe.navigate(Routes.pick(null, null))
              },
              modifier = Modifier.weight(1f))
          androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
          top.yukonga.miuix.kmp.basic.TextButton(
              text = "先保存",
              onClick = vm::saveUnlocated,
              modifier = Modifier.weight(1f),
              colors = ButtonDefaults.textButtonColorsPrimary())
        }
      }

  // 返回时表单里还有没保存的内容
  top.yukonga.miuix.kmp.window.WindowDialog(
      show = confirmLeave,
      title = if (isNew) "放弃这件？" else "放弃修改？",
      summary = if (isNew) "已填写或识别的内容不会保存。" else "修改的内容不会保存。",
      onDismissRequest = { confirmLeave = false }) {
        Column {
          if (isNew && vm.source == LabelSource.BARCODE && vm.continuous) {
            top.yukonga.miuix.kmp.basic.TextButton(
                text = "放弃这件，继续扫下一件",
                onClick = {
                  confirmLeave = false
                  vm.retake()
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp))
          }
          Row {
            top.yukonga.miuix.kmp.basic.TextButton(text = "继续编辑", onClick = { confirmLeave = false }, modifier = Modifier.weight(1f))
            androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
            top.yukonga.miuix.kmp.basic.TextButton(
                text = "放弃",
                onClick = {
                  confirmLeave = false
                  vm.discard()
                  safe.back()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColors(textColor = toneInk(Tone.DANGER)))
          }
        }
      }
}



/** 「保存前核对」：连续扫码页的核对原因 + 预核对发现的问题，错误在前 */
private fun androidx.compose.foundation.lazy.LazyListScope.precheckSection(vm: RegisterViewModel) {
  val issues = vm.precheck.sortedBy { it.level.ordinal }
  val reason = vm.reviewReason?.takeUnless { it.endsWith("保存") }
  if (issues.isEmpty() && reason == null) return
  section("保存前核对", key = "precheck", padded = true, animate = true) {
    if (reason != null) IssueLine(Level.WARN, "扫码时发现：$reason")
    issues.forEach { IssueLine(it.level, it.text) }
  }
}

@Composable
private fun IssueLine(level: Level, text: String) {
  Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
    val (label, t) =
        when (level) {
          Level.ERROR -> "错误" to Tone.DANGER
          Level.WARN -> "注意" to Tone.WARN
          Level.INFO -> "提示" to Tone.INFO
        }
    // 文字标出严重程度，不只靠颜色（色弱、强光下也分得清）
    Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = toneInk(t), modifier = Modifier.padding(top = 2.dp, end = 8.dp))
    Text(text, fontSize = 14.sp, modifier = Modifier.weight(1f))
  }
}

/** 保存按钮上方的提醒：为什么要核对（第一条问题）、地址已按常送地址纠正（可撤销） */
@Composable
private fun SaveNotices(vm: RegisterViewModel, confirming: Boolean) {
  val issues = vm.precheck.filter { it.level != Level.INFO }.sortedBy { it.level.ordinal }
  val reason = vm.reviewReason?.takeUnless { it.endsWith("保存") }
  val first = reason ?: issues.firstOrNull()?.text
  val total = issues.size + (if (reason != null) 1 else 0)
  val danger = issues.any { it.level == Level.ERROR }
  val fixed = vm.addressFixedFrom
  Column(Modifier.fillMaxWidth().animateContentSize(Motion.standard())) {
    if (first != null && vm.busy == null) {
      val t = if (danger) Tone.DANGER else Tone.WARN
      Row(
          Modifier.fillMaxWidth().padding(bottom = 8.dp).tonePanel(t, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically) {
            CIcon(Ic.Exception, null, size = 18.dp, tint = toneInk(t), accent = toneInk(t))
            Text(
                first + if (total > 1) "（共 $total 条，见${if (confirming) "照片下方" else "页面下方"}）" else "",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = tonePanelColors(t).fg,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp).weight(1f))
          }
    }
    if (fixed != null) {
      Row(
          Modifier.fillMaxWidth().padding(bottom = 8.dp).tonePanel(Tone.OK, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 4.dp),
          verticalAlignment = Alignment.CenterVertically) {
            CIcon(Ic.Check, null, size = 18.dp, tint = toneInk(Tone.OK), strokeWidth = 2.6f)
            Text(
                "地址已按常送地址纠正",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = tonePanelColors(Tone.OK).fg,
                modifier = Modifier.padding(start = 8.dp).weight(1f))
            TextButton(text = "撤销", onClick = vm::undoAddressFix, modifier = Modifier.heightIn(min = 48.dp))
          }
    }
  }
}

/** 地址输入框下方：按常送地址库纠正了什么 / 有没有很像的地址 */
@Composable
private fun AddressBookHint(vm: RegisterViewModel) {
  val fixed = vm.addressFixedFrom
  val match = vm.addressMatch
  val glass = glassMode()
  androidx.compose.animation.AnimatedVisibility(
      visible = fixed != null || match != null,
      enter = androidx.compose.animation.expandVertically(Motion.standard()) + androidx.compose.animation.fadeIn(Motion.standard()),
      exit = androidx.compose.animation.shrinkVertically(Motion.standard()) + androidx.compose.animation.fadeOut(Motion.standard())) {
        Column(
            Modifier.fillMaxWidth()
                .padding(top = 8.dp)
                .then(if (glass) Modifier.glassSurface(GlassKind.LENS, 16.dp) else Modifier.tonePanel(Tone.INFO, RoundedCornerShape(14.dp)))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
              if (fixed != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  CIcon(Ic.Check, null, size = 18.dp, tint = toneInk(Tone.OK), strokeWidth = 2.6f)
                  Text(" 已按常送地址纠正", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = toneInk(Tone.OK), modifier = Modifier.weight(1f))
                  Text("撤销", fontSize = 14.sp, color = MiuixTheme.colorScheme.primary, modifier = Modifier.touchTarget().clip(RoundedCornerShape(8.dp)).clickable { vm.undoAddressFix() }.padding(horizontal = 10.dp, vertical = 8.dp))
                }
                Text("原识别：$fixed", fontSize = 13.sp, color = inkSoft())
              } else if (match != null) {
                Text(
                    if (match.kind == com.courier.helper.logic.AddressBook.Kind.COMPLETE) "地址好像没认全，常送地址里有：" else "常送地址里有很像的：",
                    fontSize = 13.sp,
                    color = if (glass) toneInk(Tone.INFO) else tonePanelColors(Tone.INFO).fg)
                Text(match.address, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  PrimaryButton("用这个地址", onClick = vm::acceptAddressMatch, modifier = Modifier.weight(1f), height = 48.dp)
                  SecondaryButton("不是", onClick = vm::dismissAddressMatch, modifier = Modifier.width(88.dp), height = 48.dp)
                }
              }
            }
      }
}
