# GInput 的 R8 規則。
# 保留來源檔名與行號，讓 Google Play（ReTrace）和 Sentry 用 mapping.txt 還原混淆後的當機和 ANR 堆疊；
# 未還原前檔名統一顯示為 SourceFile，不會洩漏原始類別名稱。
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
