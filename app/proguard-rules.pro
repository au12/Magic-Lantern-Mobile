# A crash has to be readable from the report
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# called by the film creator's page
-keepclassmembers class com.au12.mlm.Lab { @android.webkit.JavascriptInterface <methods>; }
