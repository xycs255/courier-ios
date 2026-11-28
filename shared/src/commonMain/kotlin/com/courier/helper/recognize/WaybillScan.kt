package com.courier.helper.recognize

/** 一张面单照片的识别结果 */
data class WaybillScan(
    /** 条码识别出的运单号（照片里没有可读条码时为空） */
    val barcode: String?,
    /** OCR 文本行（阅读顺序） */
    val lines: List<String>,
    /** 保存在应用私有目录的面单照片 */
    val photoPath: String,
    /** 与 [lines] 一一对应的文字框（四个角点 x0,y0..x3,y3，按照片宽高归一化到 0~1） */
    val boxes: List<FloatArray> = emptyList(),
    /** 文字是谁识别的：云端服务商名，或「本机」 */
    val source: String = "本机",
    /** 开了云端识别但没用上时的原因（没网、额度用完等），已改用本机识别 */
    val cloudError: String? = null,
    /** 「运单号」那行有数字认得没把握（0 / 8 这类）：没扫到条形码时请快递员核对 */
    val waybillWeak: Boolean = false,
)

/** 把识别结果打包回传给登记页；[barcode] 预览里已扫出的运单号（优先用） */
fun WaybillScan?.toScanResult(barcode: String?): ScanResult =
    ScanResult(
        barcode = barcode ?: this?.barcode,
        lines = this?.lines.orEmpty(),
        photo = this?.photoPath,
        boxes = this?.boxes.orEmpty(),
        cloudError = this?.cloudError,
        source = this?.source,
        waybillWeak = this?.waybillWeak == true)
