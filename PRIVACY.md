# Privacy

Super Wallpapers for Samsung has no accounts, no ads and no tracking.

## On your phone

- The app converts the files you choose on your phone. It does not upload them.
- Converted wallpapers have no access to the internet or to your files: the app removes these permissions from them.
- Your settings and the key that signs your wallpapers stay on your phone. The app sends them nowhere.

## On the internet

The app itself connects to two places. Like every server, both see the IP address of your phone.

- **yamakoglu.com**, the developer's own site: at every start, and when you tap a link, the app asks where the page is now. It sends its name and the name of the link, and nothing about you. If there is no answer, it uses the address it knows.
- **GitHub:** at every start, the app looks for a newer version. It downloads one only when you choose to.

To stop the questions at every start, switch off **Check for updates at start** in the settings.

Links open in your browser, and the rules of those sites apply there. **Report a problem** opens GitHub's form with the model of your phone and the versions of Android, One UI and the app already filled in, so GitHub receives these when the page opens. The report itself is sent only when you submit the form, and everyone can read it then.

## Why is yamakoglu.com asked for addresses?

It protects the links against a change of address.

For each link, the app's source code already trusts one address, and the app still asks yamakoglu.com for it. If the answer is the address the app expects, it is used directly. If it is another one than the source code has, the app shows it to you, asks you to check it, and uses it only if you confirm.

This keeps the links valid if, for example, this repository on GitHub moves or the address of the developer's profile changes. You can think of it as a link shortener.

## Contact

[huseyin@yamakoglu.com](mailto:huseyin@yamakoglu.com)
