# FileShare

A fast, secure peer-to-peer file transfer app for Android using WiFi Direct. Share files instantly between devices without internet or cloud storage.

## Features

- **WiFi Direct P2P Transfer**: Transfer files between devices directly without internet connectivity
- **Fast & Secure**: Direct device-to-device communication for secure file sharing
- **No Cloud Dependency**: Files are transferred locally, keeping your data private
- **File History**: Track all your transfers with a built-in transfer history
- **Multiple File Types**: Support for various file types including documents, images, videos, and more
- **Easy to Use**: Simple and intuitive user interface for seamless file sharing
- **Nearby Device Discovery**: Automatically discover and connect to nearby devices

## Requirements

- Android OS 6.0 (API level 23) or higher
- WiFi Direct support on device
- WiFi enabled on both devices

## Installation

1. Clone the repository:
   ```bash
   git clone https://github.com/arnavg1810/FileShare.git
   cd FileShare
   ```

2. Open the project in Android Studio:
   - File → Open → Select the FileShare folder

3. Build the project:
   - Build → Make Project (or Ctrl+F9)

4. Run on an emulator or device:
   - Run → Run 'app' (or Shift+F10)

## Permissions Required

The app requires the following permissions:
- `ACCESS_WIFI_STATE`: To check WiFi status
- `CHANGE_WIFI_STATE`: To control WiFi
- `ACCESS_FINE_LOCATION`: For WiFi Direct location-based features
- `INTERNET`: For network communication
- `READ_EXTERNAL_STORAGE`: To access files for sharing
- `WRITE_EXTERNAL_STORAGE`: To save received files
- `ACCESS_NETWORK_STATE`: To monitor network connectivity
- `NEARBY_WIFI_DEVICES`: To discover nearby devices

## Project Structure

```
FileShare/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/example/fileshare/
│   │   │   │   ├── MainActivity.java              # Main app interface
│   │   │   │   ├── FilePickerActivity.java        # File selection
│   │   │   │   ├── FileTransferService.java       # Transfer logic
│   │   │   │   ├── TransferActivity.java          # Transfer UI
│   │   │   │   ├── TransferHistoryActivity.java   # History view
│   │   │   │   ├── TransferHistoryDbHelper.java   # Database management
│   │   │   │   └── WiFiDirectBroadcastReceiver.java  # WiFi Direct events
│   │   │   └── res/                               # Resources (layouts, drawables, etc.)
│   │   ├── test/                                  # Unit tests
│   │   └── androidTest/                           # Instrumented tests
│   └── build.gradle.kts
├── gradle/
├── settings.gradle.kts
├── build.gradle.kts
└── gradlew / gradlew.bat
```

## Usage

1. **Launch the App**: Open FileShare on your Android device
2. **Enable WiFi**: Ensure WiFi is enabled on both devices
3. **Discover Devices**: The app will automatically scan for nearby devices with FileShare installed
4. **Connect**: Tap on a device to connect and establish a peer-to-peer connection
5. **Select Files**: Choose files to send from your device storage
6. **Send/Receive**: Send files to the connected device or receive incoming transfers
7. **View History**: Check the transfer history to see all past transfers

## Technology Stack

- **Language**: Java
- **Framework**: Android Framework
- **WiFi Direct**: Peer-to-peer communication
- **Database**: SQLite (via TransferHistoryDbHelper)
- **Build Tool**: Gradle

## Key Components

- **MainActivity**: The main interface where users can discover and connect to other devices
- **FilePickerActivity**: Allows users to select files from their storage
- **FileTransferService**: Handles the actual file transfer logic
- **TransferActivity**: Displays the transfer progress and status
- **TransferHistoryActivity**: Shows a list of all past transfers
- **WiFiDirectBroadcastReceiver**: Listens for WiFi Direct events and manages connections

## Future Enhancements

- Batch file transfers
- Resume interrupted transfers
- File compression before transfer
- QR code-based device pairing
- Transfer speed optimization
- Support for folder transfers

## License

This project is open-source and available under the MIT License.

## Author

Arnav G

---

For issues, feature requests, or contributions, please visit the [GitHub repository](https://github.com/arnavg1810/FileShare).
