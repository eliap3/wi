# MPAndroidChart usa reflection in alcuni renderer
-keep class com.github.mikephil.charting.** { *; }
-dontwarn com.github.mikephil.charting.**

# Entità Room (i nomi dei campi corrispondono alle colonne)
-keep class com.wifilogger.app.data.db.** { *; }
