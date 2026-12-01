# PdfBox-Android: the JPEG 2000 codec (com.gemalto.jp2) is an optional add-on we don't bundle.
# PDFs with JPEG 2000 images still open, merge and split; only decoding those images is unavailable.
-dontwarn com.gemalto.jp2.**
