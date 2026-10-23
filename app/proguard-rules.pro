# PDFBox-Android: optional pieces we never use (JPEG 2000 decoder, public-key encryption).
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn javax.xml.bind.**
# PDFBox looks up its security handlers and filters by reflection.
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-keep class com.tom_roush.pdfbox.filter.** { *; }

# ML Kit finds its parts by class name (manifest meta-data) and creates them by reflection.
# R8 full mode drops constructors that only reflection uses, so keep them.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.**.*Registrar { <init>(); *; }

# Patra calls PdfBox-Android's CCITT (Group 4) encoder by name for black-and-white book pages.
-keep class com.tom_roush.pdfbox.pdmodel.graphics.image.CCITTFactory { *; }
-keep class com.tom_roush.pdfbox.filter.CCITTFaxEncoderStream** { *; }
