#!/usr/bin/env python3
"""The list of versions the app and Feather read (AltStore's form): source-json.py <version> <build> <ipa> <url>"""
import datetime, json, os, sys

version, build, ipa, url = sys.argv[1:5]
notes = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "WHATS_NEW.txt"), encoding="utf-8").read().strip()
one = {
    "version": version, "buildVersion": build, "date": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "localizedDescription": notes, "downloadURL": url, "size": os.path.getsize(ipa), "minOSVersion": "17.0",
}
icon = "https://raw.githubusercontent.com/to0olate2-wq/Project/ios/ios/App/Assets.xcassets/AppIcon.appiconset/icon-1024.png"
app = {
    "name": "The Player", "bundleIdentifier": "app.falak.player", "developerName": "The Player", "iconURL": icon,
    "localizedDescription": "Live TV, films and series from your own playlist.", "versions": [one],
    "version": version, "versionDate": one["date"], "versionDescription": notes, "downloadURL": url, "size": one["size"],
}
json.dump({"name": "The Player", "identifier": "app.falak.player.source", "iconURL": icon, "apps": [app], "news": []},
          sys.stdout, ensure_ascii=False, indent=2)
