"""Generate PipClips.kt from design/rive/pip/scene.rml: every timeline, key, value and ease.

Run from the repo root after changing the Rive file:
    python tools/pip/gen_pip_clips.py design/rive/pip/scene.rml core/design-system/src/commonMain/kotlin/dev/victorc/sunup/core/designsystem/components/pip/PipClips.kt
"""
import re
import sys

src, out = sys.argv[1], sys.argv[2]
s = open(src, encoding='utf-8').read()

PROPS = {
    ('0:100', 'y'): 'PIP_Y', ('0:100', 'scaleX'): 'PIP_SCALE_X', ('0:100', 'scaleY'): 'PIP_SCALE_Y',
    ('0:101', 'rotation'): 'BODY_TURN', ('0:102', 'rotation'): 'TWIRL',
    ('0:120', 'opacity'): 'EYES_OPEN', ('0:120', 'x'): 'EYES_OPEN_X',
    ('0:120', 'scaleX'): 'EYES_OPEN_SCALE_X', ('0:120', 'scaleY'): 'EYES_OPEN_SCALE_Y',
    ('0:130', 'opacity'): 'MOUTH_SMILE', ('0:140', 'opacity'): 'EYES_SLEEPY',
    ('0:150', 'opacity'): 'YAWN', ('0:150', 'scaleX'): 'YAWN_SCALE_X', ('0:150', 'scaleY'): 'YAWN_SCALE_Y',
    ('0:160', 'opacity'): 'EYES_HAPPY',
    ('0:170', 'opacity'): 'MOUTH_OPEN', ('0:170', 'y'): 'MOUTH_OPEN_Y',
    ('0:170', 'scaleX'): 'MOUTH_OPEN_SCALE_X', ('0:170', 'scaleY'): 'MOUTH_OPEN_SCALE_Y',
    ('0:180', 'opacity'): 'EYES_WINCE', ('0:190', 'opacity'): 'MOUTH_BRAVE',
    ('0:210', 'opacity'): 'SWEAT', ('0:210', 'y'): 'SWEAT_Y',
    ('0:220', 'scaleX'): 'RAYS_SCALE_X', ('0:220', 'scaleY'): 'RAYS_SCALE_Y',
    ('0:221', 'rotation'): 'RAYS_TURN',
    ('0:230', 'opacity'): 'ZZZ',
    ('0:231', 'y'): 'Z1_Y', ('0:231', 'opacity'): 'Z1',
    ('0:232', 'y'): 'Z2_Y', ('0:232', 'opacity'): 'Z2',
    ('0:233', 'y'): 'Z3_Y', ('0:233', 'opacity'): 'Z3',
    ('0:240', 'opacity'): 'SPARKLES', ('0:240', 'scaleX'): 'SPARKLES_SCALE_X',
    ('0:240', 'scaleY'): 'SPARKLES_SCALE_Y', ('0:240', 'rotation'): 'SPARKLES_TURN',
    ('0:250', 'opacity'): 'ARM_LEFT', ('0:250', 'rotation'): 'ARM_LEFT_TURN',
    ('0:251', 'opacity'): 'ARM_RIGHT', ('0:251', 'rotation'): 'ARM_RIGHT_TURN',
    ('0:252', 'opacity'): 'HAND_FRONT_LEFT', ('0:252', 'x'): 'HAND_FRONT_LEFT_X',
    ('0:252', 'y'): 'HAND_FRONT_LEFT_Y', ('0:252', 'rotation'): 'HAND_FRONT_LEFT_TURN',
    ('0:252', 'scaleX'): 'HAND_FRONT_LEFT_SCALE_X',
    ('0:253', 'opacity'): 'HAND_FRONT_RIGHT', ('0:253', 'rotation'): 'HAND_FRONT_RIGHT_TURN',
    ('0:254', 'opacity'): 'ARM_UP_LEFT', ('0:254', 'rotation'): 'ARM_UP_LEFT_TURN',
    ('0:255', 'opacity'): 'ARM_UP_RIGHT', ('0:255', 'rotation'): 'ARM_UP_RIGHT_TURN',
    ('0:260', 'opacity'): 'CONFETTI', ('0:260', 'scaleX'): 'CONFETTI_SCALE_X',
    ('0:260', 'scaleY'): 'CONFETTI_SCALE_Y', ('0:260', 'y'): 'CONFETTI_Y', ('0:260', 'rotation'): 'CONFETTI_TURN',
}
NAMED = {
    (0.42, 0.0, 0.58, 1.0): 'EASE_IN_OUT', (0.0, 0.0, 0.58, 1.0): 'EASE_OUT', (0.42, 0.0, 1.0, 1.0): 'EASE_IN',
    (0.0, 0.0, 0.2, 1.0): 'EASE_OUT_SOFT', (0.5, 0.0, 0.3, 1.0): 'TWIRL_EASE',
}
CLIPS = [  # (Rive id, Kotlin name)
    ('0:300', 'awakeIdle'), ('0:301', 'sleepy'), ('0:302', 'wakeUp'), ('0:303', 'happy'), ('0:304', 'rest'),
    ('0:305', 'correct'), ('0:306', 'wrong'), ('0:307', 'celebrate'), ('0:308', 'poke'), ('0:309', 'raysTurn'),
]


def num(x):
    v = float(x)
    t = ('%.7f' % v).rstrip('0').rstrip('.')
    if t in ('-0', ''):
        t = '0'
    return t + 'f'


def ease_of(kf_attrs, body):
    kind = kf_attrs.get('interpolationType', 'hold')
    if kind == 'hold':
        return 'Hold'
    if kind == 'linear':
        return 'Linear'
    if kind == 'cubic':
        m = re.search(r'<CubicEaseInterpolator([^>]*)/>', body)
        a = dict(re.findall(r'(\w+)="([^"]*)"', m.group(1)))
        key = tuple(float(a[k]) for k in ('x1', 'y1', 'x2', 'y2'))
        return NAMED.get(key) or 'Ease.Cubic(%s)' % ', '.join(num(v) for v in key)
    if kind == 'elastic':
        m = re.search(r'<ElasticInterpolator([^>]*)/>', body)
        a = dict(re.findall(r'(\w+)="([^"]*)"', m.group(1)))
        assert a.get('easingValue', 'easeOut') == 'easeOut'
        return 'Ease.ElasticOut(amplitude = %s, period = %s)' % (num(a['amplitude']), num(a['period']))
    raise ValueError(kind)


lines = []
for rid, kname in CLIPS:
    m = re.search(r'<LinearAnimation ([^>]*?)id="%s"\s*(/?)>' % re.escape(rid), s)
    attrs = dict(re.findall(r'(\w+)="([^"]*)"', m.group(1)))
    title = attrs['name']
    dur = int(attrs.get('duration', '60'))
    loop = attrs.get('loopValue', 'oneShot') == 'loop'
    tracks = []
    if m.group(2) != '/':
        end = s.index('</LinearAnimation>', m.end())
        body = s[m.end():end]
        for ko in re.finditer(r'<KeyedObject objectId="([^"]+)">(.*?)</KeyedObject>', body, re.S):
            oid = ko.group(1)
            for kp in re.finditer(r'<KeyedProperty property="([^"]+)">(.*?)</KeyedProperty>', ko.group(2), re.S):
                prop = PROPS[(oid, kp.group(1))]
                keys = []
                for kf in re.finditer(r'<KeyFrameDouble([^>]*?)(?:/>|>(.*?)</KeyFrameDouble>)', kp.group(2), re.S):
                    a = dict(re.findall(r'(\w+)="([^"]*)"', kf.group(1)))
                    frame = int(a.get('frame', '0'))
                    keys.append('Key(%d, %s, %s)' % (frame, num(a['value']), ease_of(a, kf.group(2) or '')))
                tracks.append((prop, keys))
    lines.append('    /** Rive timeline "%s": %d frames%s. */' % (title, dur, ', loops' if loop else ''))
    lines.append('    val %s = PipClip(' % kname)
    lines.append('        name = "%s",' % title)
    lines.append('        frames = %d,' % dur)
    lines.append('        loops = %s,' % ('true' if loop else 'false'))
    if not tracks:
        lines.append('        tracks = emptyList(),')
    else:
        lines.append('        tracks = listOf(')
        for prop, keys in tracks:
            if len(keys) == 1:
                lines.append('            Track(PipProp.%s, %s),' % (prop, keys[0]))
            else:
                lines.append('            Track(')
                lines.append('                PipProp.%s,' % prop)
                for k in keys:
                    lines.append('                %s,' % k)
                lines.append('            ),')
        lines.append('        ),')
    lines.append('    )')
    lines.append('')

header = '''package dev.victorc.sunup.core.designsystem.components.pip

import dev.victorc.sunup.core.designsystem.components.pip.Ease.Companion.EASE_IN
import dev.victorc.sunup.core.designsystem.components.pip.Ease.Companion.EASE_IN_OUT
import dev.victorc.sunup.core.designsystem.components.pip.Ease.Companion.EASE_OUT
import dev.victorc.sunup.core.designsystem.components.pip.Ease.Companion.EASE_OUT_SOFT
import dev.victorc.sunup.core.designsystem.components.pip.Ease.Companion.TWIRL_EASE
import dev.victorc.sunup.core.designsystem.components.pip.Ease.Hold
import dev.victorc.sunup.core.designsystem.components.pip.Ease.Linear

/**
 * Pip's timelines, key for key from the Rive file (design/rive/pip/scene.rml): the same
 * frames (60 a second), values and eases. Values are in the Rive file's units: the face's
 * shapes in the sheet's pixels, everything above them in artboard units, turns in radians.
 *
 * Mood loops key every property a reaction touches, so Pip settles back after each reaction.
 *
 * Generated by tools/pip/gen_pip_clips.py from the Rive file; don't edit by hand.
 */
internal object PipClips {
'''
open(out, 'w', encoding='utf-8', newline='\n').write(header + '\n'.join(lines).rstrip() + '\n}\n')
print('clips', len(CLIPS), 'lines', len(lines))
