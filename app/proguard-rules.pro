# PDFBox-Android: optional pieces we never use (JPEG 2000 decoder, public-key encryption).
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn javax.xml.bind.**
# PDFBox looks up its security handlers and filters by reflection.
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-keep class com.tom_roush.pdfbox.filter.** { *; }
