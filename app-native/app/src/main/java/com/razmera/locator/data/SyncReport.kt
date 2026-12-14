package com.razmera.locator.data

/** What one sync actually did, so the screen can say it out loud instead of failing quietly. */
data class SyncReport(
    val total: Int,
    val uploaded: Boolean,
    val uploadedCount: Int,
    val downloadedCount: Int
) {
    val message: String
        get() = when {
            uploaded && uploadedCount > 0 && downloadedCount > 0 ->
                "تمت المزامنة: رفعت $uploadedCount ونزلت $downloadedCount — الإجمالي $total"
            uploaded && uploadedCount > 0 ->
                "تمت المزامنة: رفعت $uploadedCount اسم للسحابة — الإجمالي $total"
            downloadedCount > 0 ->
                "تمت المزامنة: نزلت $downloadedCount اسم من السحابة — الإجمالي $total"
            uploaded ->
                "تمت المزامنة ورفعت التعديلات — الإجمالي $total"
            else ->
                "السحابة مطابقة للموجود على الجهاز — $total اسم"
        }
}
