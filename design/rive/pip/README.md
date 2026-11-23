# Pip in Rive (test)

A Rive version of Pip, built with the Rive CLI from `scene.rml` and `data/view_model.rml`.
It is a test of how Pip could move; nothing in the app uses it yet.

The design is the new Pip from the character sheet: a scalloped sun with 12 points, a round face,
big eyes and stubby arms. The neutral pose was measured from the sheet and matches it when laid over
it; the other poses follow the sheet's faces, arms and effects. The first version, today's Pip with
moving rays, is in git at `d7a0a62`.

## What it does

Set `mood` for Pip's resting loop; fire a trigger for a one-off reaction.

| Input | Kind | What Pip does |
|---|---|---|
| `mood=sleepy` | enum | eyes shut, a little "o" mouth opening and closing, Zs float up, arms hanging |
| `mood=awake` | enum | breathing with a gentle arm swing, a glance to the side, a double blink. From sleepy, plays the wake-up first: squash, spring up with a big stretch (arms up), eyes pop open |
| `mood=happy` | enum | little hops, arms up and waving, the big grin |
| `correct` | trigger | a jump with a tilt, arms thrown up, sparkles |
| `wrong` | trigger | a hand to the cheek, > < eyes under worried brows, a head shake, a sweat drop |
| `celebrate` | trigger | a big jump with a full spin, arms up, confetti |
| `poke` | trigger | a jelly wobble, a giggle and a hug; tapping Pip's face fires it too |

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
- Everything inside the `Art` node is written in the sheet's own pixels (it scales them 1.5x), so a
  shape can be checked against the sheet number for number.
- The arms sit in front of the rays and behind the face, and turn at the shoulder. There are two
  arm drawings, each traced from the sheet: hanging (neutral and sleepy: a smooth teardrop with a
  small finger at the inner bottom corner) and raised (celebration, waking, happy and correct: a
  round paw with one small finger on top, near the wrist). The animations swap them as the arms
  lift. Hands that cover the face (the cheek in `wrong`, the hug in `poke`) are separate front
  copies of the hanging arm, shown only then.
- The artboard has no background, so it sits on any screen colour.

## Getting a .riv for the app

The preview builds in memory only. `rive design/rive/pip --publish` writes `build/pip.riv`, needs
`rive login`, and on the Free plan adds Rive's watermark (the splash).
