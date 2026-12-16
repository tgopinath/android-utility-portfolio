"""Builds one privacy-policy page per app into ./site/<module name>/index.html.

Host the site folder anywhere (GitHub Pages, Vercel, …) and set in ~/.gradle/gradle.properties:
    portfolio.privacyPolicyBaseUrl=https://<your host>      # app pages are <base>/<module name>
    portfolio.contactEmail=<support address>

Usage:  python3 build.py "<publisher name>" "<contact email>"
"""
import html, os, sys

UPDATED = "16 December 2026"

COMMON_OFF_DEVICE = [
    ("No advertising", "The app shows no ads and contains no advertising SDK. It does not use your device's advertising ID."),
    ("Firebase Analytics and Crashlytics (optional)", "If usage and crash reports are switched on in Settings, Google Firebase receives which tools you open and crash details. It never receives what you type, save or scan. You can switch this off in Settings at any time."),
]

APPS = {
    "calculator-hub": dict(name="Calculator Hub", permissions=[], extra=[
        ("Currency rates", "The currency converter downloads public exchange rates from api.frankfurter.dev. Nothing you enter is sent; like any website, the service sees your device's IP address."),
    ]),
    "life-organizer": dict(name="Life Organizer", permissions=[
        ("Notifications", "to show the reminders you create."),
        ("Microphone", "only while you record a voice note. Recordings stay on your device."),
    ], extra=[
        ("Scanning", "Document and QR-code scanning use Google Play services' on-device scanners. Images are processed on your phone and not uploaded by the app."),
        ("Notes sync (optional)", "If you turn on notes sync, each Quick Note is encrypted on your phone with a key made from your sync code and stored in Google Firebase Realtime Database. The server only holds encrypted notes under an id derived from the code; it can't read them. Turn sync off at any time; delete all data also forgets the code on this phone."),
    ]),
    "time-tools": dict(name="Time Tools", permissions=[
        ("Notifications and full-screen alerts", "so alarms and timers can ring, including over the lock screen."),
        ("Exact alarms", "so alarms and timers go off on the exact minute."),
        ("Start at boot", "to set your alarms again after the phone restarts."),
    ], extra=[]),
    "phone-toolkit": dict(name="Phone Toolkit", permissions=[
        ("Usage access", "granted by you in system settings, to show screen time and data usage. This information is read on your device and never stored elsewhere or sent anywhere."),
        ("Location and nearby Wi-Fi devices", "to list Wi-Fi networks and show the connected network's name. Your location is not stored or sent."),
        ("Camera", "for the magnifier, colour picker and Camera Measure, live only. Nothing is recorded or saved unless you save it. Camera Measure uses Google Play Services for AR on phones that support it, which processes the camera image on the device."),
        ("Microphone", "for the sound meter, live only. Nothing is recorded."),
    ], extra=[
        ("Speed test", "The internet speed test downloads and uploads test data with speed.cloudflare.com. Cloudflare sees your IP address, as with any website. No personal information is sent."),
    ]),
    "file-master": dict(name="File Master", permissions=[
        ("Microphone", "only while you use Speech to Text. Speech is turned into text by your device's speech service; the app does not keep the audio."),
        ("Nearby devices (Bluetooth, Wi-Fi, and location on Android 12 and older)", "only on Share Files Nearby, to find the other phone and send files to it directly. Your location is not stored or sent."),
    ], extra=[
        ("Sharing nearby", "Files sent with Share Files Nearby go straight to the phone you choose over Bluetooth and Wi-Fi, through Google Play services Nearby Connections, not through the internet or any server."),
        ("Your files", "Files are opened through Android's file picker, processed on your phone and saved where you choose. The app never uploads them. Text recognition (OCR) runs on your device with Google ML Kit."),
    ]),
    "home-assistant": dict(name="Home & Daily", permissions=[
        ("Notifications", "to show water, medicine, plant and other reminders you set."),
        ("Location", "only when you tap the button in Parking Reminder, to save where you parked. The location is kept on your phone and never sent."),
        ("Exact alarms", "so laundry and other timers go off on time."),
        ("Health Connect (optional)", "write access to hydration only, if you turn on saving drinks to Health Connect in Water Intake. The app never reads your health data."),
    ], extra=[
        ("Medicine reminders", "Medicine reminders only remind you of what you enter. They are not medical advice."),
    ]),
}


def page(key, app, publisher, email):
    e = html.escape
    sections = [
        ("What the app stores", f"Everything you type, save or create in {app['name']} is stored only on your device. There is no account and the app has no server of its own. Android's own encrypted backup may include this data if you have backup turned on."),
    ]
    sections += app["extra"]
    sections += COMMON_OFF_DEVICE
    perms = "".join(f"<li><strong>{e(p)}</strong>: {e(w)}</li>" for p, w in app["permissions"])
    perm_html = (f"<h2>Permissions</h2><p>Each permission is asked for only when you use the feature that needs it.</p><ul>{perms}</ul>" if perms
                 else "<h2>Permissions</h2><p>The app asks for no special permissions.</p>")
    body = "".join(f"<h2>{e(t)}</h2><p>{e(b)}</p>" for t, b in sections)
    return f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{e(app['name'])} privacy policy</title>
<style>body{{font:16px/1.6 system-ui,sans-serif;max-width:680px;margin:0 auto;padding:24px 16px;color:#1d1d1f;background:#fff}}h1{{font-size:28px}}h2{{font-size:18px;margin-top:28px}}@media (prefers-color-scheme:dark){{body{{color:#eee;background:#111}}a{{color:#8ab4ff}}}}</style>
</head><body>
<h1>{e(app['name'])} privacy policy</h1>
<p>Last updated {UPDATED}. {e(app['name'])} is published by {e(publisher)}.</p>
{body}
{perm_html}
<h2>Children</h2><p>{e(app['name'])} is meant for a general audience and is not designed for children under 13.</p>
<h2>Deleting your data</h2><p>Settings → Delete all my data removes everything the app stored. Uninstalling the app also removes it. Analytics data held by Google is covered by Google's privacy policy: https://policies.google.com/privacy.</p>
<h2>Changes</h2><p>If this policy changes, the new version will be posted on this page with a new date.</p>
<h2>Contact</h2><p>Questions: <a href="mailto:{e(email)}">{e(email)}</a></p>
</body></html>
"""


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    publisher, email = sys.argv[1], sys.argv[2]
    root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "site")
    for key, app in APPS.items():
        os.makedirs(os.path.join(root, key), exist_ok=True)
        with open(os.path.join(root, key, "index.html"), "w") as f:
            f.write(page(key, app, publisher, email))
        print("wrote", os.path.join(root, key, "index.html"))
