# Ultra Fast Files Share - R8/ProGuard rules.
# The app uses no reflection-based serialization of its own types, so the
# defaults are sufficient. Play-services libraries ship their own consumer rules.
# Keep the Nearby Connections callback surface intact (it is invoked from native/GMS):
-keep class com.google.android.gms.nearby.connection.** { *; }
