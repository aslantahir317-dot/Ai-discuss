# AI Discuss on Android (Firefox)

This mobile build adapts AI Discuss for Firefox Android.

## Supported web sessions
- ChatGPT
- Claude
- Gemini
- Grok (experimental adapter)
- Sumus workspace shortcut (opens the Sumus website; not a direct AI Discuss participant)

## What it does
- Opens the AI Discuss console from the Firefox toolbar popup.
- Uses content scripts on supported AI website tabs.
- Sends prompts through pages where you have signed in yourself and attempts to capture visible replies.
- Keeps discussion data in browser-local storage when session storage is unavailable.

## Setup after signing
1. Install the signed AI Discuss add-on in Firefox for Android.
2. Open ChatGPT, Claude, Gemini, and/or Grok in Firefox tabs and sign in to each provider yourself.
3. Refresh each AI tab once after installation.
4. Open AI Discuss from the Firefox toolbar.
5. Select connected AIs and send a prompt.

## Important limitations
- This uses provider website interfaces, not official APIs. Website changes can break selectors.
- Grok support is experimental and has not been tested on a physical Android device. Its web interface may behave differently in Firefox.
- This does not import sessions from separate native Android apps. Sign in to provider websites inside Firefox.
- Never share browser profile data, cookies, passwords, or session tokens.
- This is a Firefox Android extension build, not a standalone APK.
- It has not passed Mozilla review or on-device testing. Do not treat it as a finished release.

## Sumus workspace
The AI Discuss popup includes an **Open Sumus Workspace** link. Sumus is a separate multi-agent workspace, so this shortcut opens Sumus in a new browser tab; it does not send AI Discuss prompts into Sumus or capture Sumus replies.
