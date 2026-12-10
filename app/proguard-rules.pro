# Module-specific keep rules for JNA/UniFFI and gomobile live in
# core/protocol/consumer-rules.pro and core/wireguard/consumer-rules.pro.
# Kotlinx serialization and AndroidX libraries ship their own consumer rules.

# Navigation 3 polymorphic Route keys are serialized to SavedState; keep their
# serializers and companion objects intact under R8 full mode.
-keep,includedescriptorclasses class app.pinnace.android.ui.navigation.Route** { *; }
-keep,includedescriptorclasses class app.pinnace.android.data.**$$serializer { *; }
