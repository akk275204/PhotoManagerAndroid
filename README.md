# Photo Manager Android App

## Open in Android Studio
1. Extract this ZIP file.
2. Open Android Studio.
3. Choose **Open** and select the `PhotoManagerAndroid` folder.
4. Wait for Gradle sync to finish.
5. Connect an Android phone with USB debugging enabled, or use an emulator.
6. Press **Run**.

## Features in this starter version
- Offline folder and nested-folder structure
- Folder notes and photo notes
- Import multiple images (copies them into app-private storage)
- Rename and delete folders
- Delete photos
- Export a ZIP backup (metadata + images) to a folder selected with Android's file picker
- Restore from a previously exported ZIP backup
- Move and copy photos between folders
- Search current folder's folders, photos, and notes

## Important
This is an Android Studio source project, not a prebuilt APK. Android Studio needs internet access once to download Gradle and dependencies. Imported photos are stored in the app's private storage. Uninstalling the app removes that private data, so export/backup should be added before relying on it as the only copy.

## Backup and restore
Use the **Backup** button and choose a destination in Android's file picker. To restore, choose a previously created PhotoManager ZIP backup. Restore replaces the app's current folder/photo library, so make a backup first if you want to keep the current data.
