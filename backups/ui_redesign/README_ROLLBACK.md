# UI Redesign Rollback Guide

All original unmodified files prior to the Yeetalk-style glassmorphic UI redesign are saved in this folder (`backups/ui_redesign/`), outside `app/src/` so they are not compiled by Gradle.

## Backed-up Files & Restore Commands

Run any single command from the project root (`/app/applet`) to restore an individual file, or restore all of them at once:

### 1. Voice Room Main Stage
- `backups/ui_redesign/ui/screens/SpeakerSeatsGrid.kt` -> `app/src/main/java/com/example/ui/screens/SpeakerSeatsGrid.kt`
- `backups/ui_redesign/ui/screens/VoiceRoomScreen.kt` -> `app/src/main/java/com/example/ui/screens/VoiceRoomScreen.kt`

### 2. Voice Room Sheets & Summary
- `backups/ui_redesign/ui/screens/PeopleSheet.kt` -> `app/src/main/java/com/example/ui/screens/PeopleSheet.kt`
- `backups/ui_redesign/ui/screens/EditRoomSheet.kt` -> `app/src/main/java/com/example/ui/screens/EditRoomSheet.kt`
- `backups/ui_redesign/ui/screens/RoomEndedScreen.kt` -> `app/src/main/java/com/example/ui/screens/RoomEndedScreen.kt`

### 3. Home & Rooms Discovery
- `backups/ui_redesign/ui/screens/home/components/HomeGreetingCard.kt` -> `app/src/main/java/com/example/ui/screens/home/components/HomeGreetingCard.kt`
- `backups/ui_redesign/ui/screens/home/components/LiveVoiceRoomCard.kt` -> `app/src/main/java/com/example/ui/screens/home/components/LiveVoiceRoomCard.kt`
- `backups/ui_redesign/ui/screens/home/components/AnimatedRoomBanner.kt` -> `app/src/main/java/com/example/ui/screens/home/components/AnimatedRoomBanner.kt`
- `backups/ui_redesign/ui/screens/home/tabs/RoomsTabContent.kt` -> `app/src/main/java/com/example/ui/screens/home/tabs/RoomsTabContent.kt`

### 4. Profile & Social Feed
- `backups/ui_redesign/ui/screens/home/tabs/ProfileTabContent.kt` -> `app/src/main/java/com/example/ui/screens/home/tabs/ProfileTabContent.kt`
- `backups/ui_redesign/ui/screens/UserProfileFeedScreen.kt` -> `app/src/main/java/com/example/ui/screens/UserProfileFeedScreen.kt`

## Quick Restore All
```bash
cp -r backups/ui_redesign/ui/* app/src/main/java/com/example/ui/
```
