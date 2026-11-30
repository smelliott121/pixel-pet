# Pixel Pet

A retro, Tamagotchi-style pixel pet that lives in an Android home screen widget.
Feed, play, clean, give medicine and switch the light off, all from the widget.

## Install
1. Open the **Releases** page of this repo on your phone and download `PixelPet.apk`.
2. Open it and allow "install unknown apps" for your browser when asked.
3. Long-press the home screen → Widgets → Pixel Pet.

Every push to `main` builds a new APK automatically (GitHub Actions). New builds install over the old one and keep your pet.

## How it works
- Hunger and joy drop over time; poop piles up; leave poop or hunger too long and it gets sick (2 doses of MEDS).
- It sleeps at night (default 21:30–07:30, change in the app). Turn the light off.
- Every egg hatches into a random species: red panda, penguin or dragon.
- It grows egg → baby → kid → teen → adult. Care mistakes (empty hearts, lights left on) decide the look:
  great care earns a crown, bad care leaves it scruffy with flies buzzing round.
- Neglect it and it dies. Tap the screen for a new egg.

## Galaxy Z Flip cover screen
The app includes a second widget, **Pixel Pet (cover screen)**, flagged for Samsung's cover screen (FlexWindow).
It shares the same pet as the home screen widget, so feeding it on one updates the other.

1. Install the latest build.
2. Open the phone, go to Settings → Cover screen → Widgets, and add **Pixel Pet (cover screen)**.
3. If it isn't listed, use a widget host app such as CoverWidgets to place the normal widget there instead.
