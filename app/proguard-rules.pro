# CleanHome uses no reflection. The notification listener is referenced from the manifest, which R8 keeps.
-keep class com.cleanhome.tv.media.MediaListenerService { <init>(); }
