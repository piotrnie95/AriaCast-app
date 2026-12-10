#!/usr/bin/env python3
"""MicCast minimal microphone -> Google Cast patch for AriaCast source.
Stop on mismatches: never silently patch a different upstream version.
"""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ROOT = Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path.cwd()
SRC = ROOT / "app/src/main/java/com/aria/ariacast"
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"
assert MANIFEST.exists() and SRC.exists(), "Use on the AriaCast repository root."

new_manifest = '''<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <!-- Only microphone / network. Does NOT request notification access. -->
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
    <uses-permission android:name="android.permission.CHANGE_WIFI_MULTICAST_STATE" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.WAKE_LOCK" />
    <uses-feature android:name="android.hardware.microphone" android:required="true" />
    <uses-feature android:name="android.hardware.touchscreen" android:required="false" />
    <application android:name=".AriaCastApp"
        android:allowBackup="false"
        android:icon="@mipmap/ic_launcher"
        android:label="MicCast"
        android:supportsRtl="true"
        android:networkSecurityConfig="@xml/network_security_config"
        android:theme="@style/Theme.AriaCast">
        <service android:name=".AudioCastService"
            android:foregroundServiceType="microphone"
            android:exported="false" />
        <activity android:name=".MainActivity"
            android:exported="true"
            android:launchMode="singleTask">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>'''

changes = {}
def replace(path, old, new):
    p=Path(path)
    src=changes.get(p, p.read_text(encoding="utf-8"))
    count=src.count(old)
    if count!=1:
        raise RuntimeError(f"Mismatch: {p}: {old[:75]!r}, matches={count}")
    changes[p]=src.replace(old,new)

main=SRC/"MainActivity.kt"
replace(main, 'prefs = getSharedPreferences(AudioCastService.PREFS_NAME, Context.MODE_PRIVATE)',
    'prefs = getSharedPreferences(AudioCastService.PREFS_NAME, Context.MODE_PRIVATE)\n        prefs.edit()\n            .putBoolean(ProtocolsActivity.KEY_GOOGLE_CAST_ENABLED, true)\n            .putBoolean(ProtocolsActivity.KEY_AIRPLAY_ENABLED, false)\n            .putBoolean(ProtocolsActivity.KEY_AIRPLAY2_ENABLED, false)\n            .putBoolean(ProtocolsActivity.KEY_DLNA_ENABLED, false)\n            .putBoolean(ProtocolsActivity.KEY_SNAPCAST_ENABLED, false)\n            .putBoolean(ProtocolsActivity.KEY_VBAN_ENABLED, false)\n            .apply()')
replace(main, '_notificationAccess.value = MediaNotificationListener.isEnabled(this)',
    '_notificationAccess.value = true // notification listener not installed in MicCast')
replace(main, '''override fun requestNotificationAccess() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }''', 'override fun requestNotificationAccess() { /* removed */ }')
replace(main, '''override fun castTo(servers: List<Server>, source: SourceKind, inputDeviceId: Int?) {
        if (servers.isEmpty()) return''',
    '''override fun castTo(servers: List<Server>, source: SourceKind, inputDeviceId: Int?) {
        if (servers.isEmpty() || source != SourceKind.MICROPHONE ||
            servers.any { it.platform != "Google Cast" }) return''')
replace(main,'lifecycleScope.launch { updateManager.checkForUpdates(manual = false) }',
    '// Automatic upstream update disabled in MicCast')
replace(main,'!prefs.getBoolean(KEY_ONBOARDED, false) -> Screen.ONBOARDING',
    '!prefs.getBoolean(KEY_ONBOARDED, false) -> Screen.HOME // no onboarding needed')

app=SRC/"ui/AriaApp.kt"
replace(app,'''    Destination(Screen.RECEIVE, R.string.nav_receive, Icons.Outlined.Speaker, Icons.Filled.Speaker),
    Destination(Screen.SETTINGS, R.string.settings, Icons.Outlined.Settings, Icons.Filled.Settings),
''','')

send=SRC/"ui/home/SendScreen.kt"
replace(send,'SourceKind.fromId(prefs.getString(KEY_SOURCE, null)) ?: SourceKind.SYSTEM_CAPTURE',
    'SourceKind.MICROPHONE')
replace(send,'''            item { Notices(controller) }
            item { SourcePicker(controller, selection) }
            item { Speakers(controller, selection) }
            item { Groups(controller, selection) }
            item { MusicAssistantPanel(controller) }
            item { PluginPanels() }''','''            item { SourcePicker(controller, selection) }
            item { Speakers(controller, selection) }''')
replace(send,'''            SourceChip(stringResource(R.string.source_apps), Icons.Filled.MusicNote, selection.source == SourceKind.SYSTEM_CAPTURE) { choose(SourceKind.SYSTEM_CAPTURE) }
''','')
replace(send,'''            if (companionStatus is CompanionStatus.Connected) {
                SourceChip(stringResource(R.string.companion), Icons.Filled.Usb, selection.source == SourceKind.COMPANION_USB) { choose(SourceKind.COMPANION_USB) }
            }
            if (receiving) {
                SourceChip(stringResource(R.string.source_received), Icons.Filled.Speaker, selection.source == SourceKind.RECEIVER) { choose(SourceKind.RECEIVER) }
            }
''','')
replace(send,'''private fun Speakers(controller: AppController, selection: SourceSelection) {
    val servers by controller.servers.collectAsState()''',
    '''private fun Speakers(controller: AppController, selection: SourceSelection) {
    val allServers by controller.servers.collectAsState()
    val servers = allServers.filter { it.platform == "Google Cast" }''')
replace(send,'private val MANUAL_PROTOCOLS = listOf("AriaCast", "AirPlay2", "AirPlay", "Google Cast", VbanProtocol.PLATFORM)',
    'private val MANUAL_PROTOCOLS = listOf("Google Cast")')

# All replacements are checked before source files are overwritten.
ET.fromstring(new_manifest)
for p, content in changes.items():
    p.write_text(content, encoding="utf-8")
MANIFEST.write_text(new_manifest, encoding="utf-8")
print("MicCast patch applied; manifest has no notification listener.")
