# Règles R8 (réduction du code en release) — exigence Play Store « DEX > 10 Mo » (février 2027).
# R8 retire le code inutilisé et renomme le reste. Ce qui est appelé « de l'extérieur » doit être gardé ici.

# Petit serveur d'enregistrement lancé par son nom via app_process (CallRecorder) : nom et main() intacts.
-keep class fr.soaresden.diallo.rec.RecServer {
    public static void main(java.lang.String[]);
}

# Bibliothèques qui chargent du code par réflexion (fournisseurs TLS/crypto) : gardées telles quelles.
-keep class io.github.muntashirakon.adb.** { *; }
-keep class org.conscrypt.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class de.sciss.jump3r.** { *; }

# Classes optionnelles référencées par ces bibliothèques mais absentes d'Android.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn sun.security.**
-dontwarn javax.naming.**
-dontwarn javax.sound.sampled.**   # jump3r : partie Java SE inutilisée (on encode nous-mêmes le PCM)
