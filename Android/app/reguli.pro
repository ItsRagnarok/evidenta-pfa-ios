# Kotlin serialization și ML Kit își aduc regulile. Numele enumerărilor se scriu în fișier.
-keepclassmembers enum ro.evidentapfa.core.** { *; }

# Cititorul de documente (ML Kit) cade cu NullPointerException dacă R8 îi optimizează clasele, iar regulile lui nu ajung.
# Verificat de proba-lansare.py, care citește un PDF în varianta de lansare.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }

# Intrarea cu Google: furnizorul se caută după nume.
-keep class androidx.credentials.playservices.** { *; }
