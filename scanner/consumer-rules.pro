# Keep rules for apps that shrink with R8 and use this module.
#
# ML Kit (barcode-scanning 17.3.0) creates its component registrars by reflection, from
# the classes listed in its manifest. It depends on firebase-components 16.1.0, whose keep
# rule keeps those classes but not their no-argument constructors, so under R8 full mode
# (AGP's default) ML Kit fails to initialize and BarcodeScanning.getClient() crashes.
# firebase-components 19.0.0 and later ship this corrected rule.
-keep class * implements com.google.firebase.components.ComponentRegistrar { void <init>(); }
