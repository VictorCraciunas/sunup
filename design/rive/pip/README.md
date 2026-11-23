# Pip in Rive (test)

A Rive version of Pip, built with the Rive CLI from `scene.rml` and `data/view_model.rml`.
It is a test of how Pip could move; nothing in the app uses it yet.

## What it does

Set `mood` for Pip's resting loop; fire a trigger for a one-off reaction.

| Input | Kind | What Pip does |
|---|---|---|
| `mood=sleepy` | enum | eyes shut, slow yawn, Zs float up, rays droop |
| `mood=awake` | enum | breathing, a glance to the side, a double blink. From sleepy, plays the wake-up first: squash, spring up, eyes pop open, rays burst |
| `mood=happy` | enum | little hops with a squash on each landing |
| `correct` | trigger | a jump with a tilt, rays burst, sparkles |
| `wrong` | trigger | a soft wince, a head shake, a sweat drop |
| `celebrate` | trigger | a big jump with a full spin and a sparkle burst |
| `poke` | trigger | a jelly wobble and a giggle; tapping Pip's face fires it too |

## Try it

```bash
rive design/rive/pip                        # preview window; rebuilds on save
rive design/rive/pip --data=mood=sleepy     # start asleep
```

While the window is open, type in its terminal:

```
data mood=awake
data correct=1
data wrong=1
data celebrate=1
data mood=happy
```

Or click Pip's face.

On a phone (installs Rive's player on the device over adb):

```bash
rive design/rive/pip --android
```

## How it is built

- The state machine has three layers: **Mood** (the resting loop), **Reactions** (one-shots, a later
  layer, so they win while they play) and **Rays** (a slow spin).
- Every mood timeline keys every property a reaction touches, so Pip settles back after each reaction.
- Faces are sets of shapes shown and hidden by keying their opacity.
- The artboard has no background, so it sits on any screen colour.

## Getting a .riv for the app

The preview builds in memory only. `rive design/rive/pip --publish` writes `build/pip.riv`, needs
`rive login`, and on the Free plan adds Rive's watermark (the splash).
