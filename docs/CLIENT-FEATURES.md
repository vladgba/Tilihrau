# Android Telegram client feature inventory

The comparison uses the 17 local reference checkouts and Telegram X at
`ee82d33`. Each row groups features found in the reference README, source,
or settings. A feature listed against a derivative may also be inherited
from its parent. This is a source inventory. It does not cover every setting
in every fork, recent releases without matching public source, or features
that can only be verified with a live account.

| Reference | Features visible in the checkout |
| --- | --- |
| Official Telegram | Chats, channels, groups, topics, Stories, folders, calls, media, bots, mini apps, Business, Premium and account management. Use it as the protocol and product baseline when comparing forks. |
| AyuGram | Read and typing controls, edited and deleted message history and markers, message filtering, and AyuSync for read state and history. The available Android source is a 2023 snapshot. |
| Cherrygram | Custom main tabs and preferences for appearance, chats, messages, camera and privacy. Settings and feature hooks are in the Cherrygram source package. |
| Forkgram | First message shortcut, unread chat placement, original forwarding date, full member counts, optional in-app camera, rear camera for video messages, local pins, media sharing, captioned GIFs, profile photo date, archive shortcut, profile info shortcuts, last-seen dots and RSS podcasts. |
| Mercurygram | UnifiedPush, MapLibre, profile IDs and name copying, startup folder, local folders and pins, decorated-name search, administrator list, message details, media-resolution preservation, Stories and promo controls, composer counter, first message shortcut, typed search operators, QR login, bulk proxy removal, system emoji, and compose-time translation and mentions. |
| Nagram | NekoX-derived features, message combining, text styling, inverted replies, quick reply, undo and redo, scrollable previews, noise suppression and voice enhancement. |
| NagramX | Neko-derived chat and appearance settings, custom forum tabs, settings backup, and LLM configuration. |
| NagramXF | Custom forum tabs, assistant configuration, feed settings, separate viewing and messaging privacy controls, and Nagram-derived settings. |
| NekoX | The Nagram README documents inherited proxy subscriptions and tools, sticker backups, OpenCC, alternate translation providers, Persian calendar, chat sorting, configurable link previews, QR actions, bulk chat actions, text replacement, external cache and alternate notification builds. Treat inherited capabilities as requiring confirmation in the checked-out NekoX revision. |
| Nekogram | Appearance, chat and emoji preferences, translation controls, accessibility options, passcode settings and settings backup. |
| Nicegram | Assistant tab, AI bot settings, additional translation settings and Nicegram account or subscription integration. |
| OctoGram | AI provider configuration and chat tools, customizable context menus and drawer, settings import, camera controls, privacy settings and emoji packs. |
| Plus Messenger | The 2019 source is a historical reference. Current Plus Messenger store features were outside this checkout comparison. |
| Telegram-FOSS | OpenStreetMap location sharing, Noto emoji, Telegram-backed push, location intents, static map previews and a build without several Google services. |
| XGram | TDLib-based reference for forum layouts and topic actions, communities, read and typing controls, local message history, bookmarks, local names, configurable composer and message menus, link cleanup, icon packs, Material You, foldable layout, settings search and backup, verified app updates, QR and email login, downloads, proxy rules and chat export. |
| exteraGram | Python plugin SDK and settings, Material You, icon packs, alternate app icons and extra interface and chat options. |
| iMe | Saved Messages organization, filtered chat lists, folders, management tabs, compact layout, account switching, call confirmation, first message shortcut, translation, OCR and transcription, sticker text, external forwarding, assistants and wallet. The available source is a 2020 snapshot. |

## Telegram X status

| Capability | Status |
| --- | --- |
| Rear camera for round video messages | Already available through `Settings.startRoundWithRear` and the chat appearance settings. |
| Profile peer ID and copying an ID | Already available through the profile ID row. |
| Jump to the beginning from the date picker | Already available in chat search. |
| Go to first message in the chat menu | Added for eligible main chat histories using Telegram X's existing history navigation. |
| Next unread channel | Added to the channel menu and as an upward swipe from the end of the channel. The search stays in the source chat list. |
| Copy a profile's display name | Added to the profile menu. |
| Copy an HTTP or HTTPS link without common tracking parameters | Added to the web-link options menu when recognized trackers are present. |
| Live composer counter, configurable startup folder, typed search operators, local bookmarks, configurable context menus, settings backup, and chat export | Pending comparison and implementation. |
| Forum and community parity, foldable layouts, push providers, maps, plugin execution, AI and wallet integrations | Larger areas still pending. Each needs comparison against the existing Telegram X and TDLib behavior. |
| Message retention, privacy modifiers and features involving service limits | Recorded where visible in the references. Behavior, account scope, and data handling need separate review before implementation. |
