# AI Discuss on Android (Firefox)

This mobile build adapts the existing AI Discuss extension for Firefox Android.

## What it does
- Opens the existing console from the Firefox toolbar popup.
- Uses content scripts on ChatGPT, Claude, and Gemini tabs.
- Sends prompts through the already signed-in web pages and captures their visible replies.
- Keeps discussion data in browser-local storage when session storage is unavailable.

## Install status
This is a Firefox Android extension build, not a standalone APK. Firefox requires extensions to be signed by Mozilla for normal installation on Android. The manifest in this branch is prepared for AMO signing; it must be packaged and submitted to addons.mozilla.org before it can be installed through the normal Firefox Android add-ons flow.

## Setup after it is signed
1. Install the signed AI Discuss add-on in Firefox for Android.
2. Open ChatGPT, Claude, and/or Gemini in Firefox tabs and sign in to each provider yourself.
3. Refresh each AI tab once after installation.
4. Open AI Discuss from the Firefox toolbar.
5. Select connected AIs and send a prompt.

## Important limitations
- This uses each provider's website interface, not an official API. Provider page changes can break selectors.
- This does not import sessions from separate native Android apps. Sign in to the providers inside Firefox.
- Never share browser profile data, cookies, passwords, or session tokens.
- This build has not yet passed Mozilla's review or on-device testing. Do not treat it as a finished APK.
