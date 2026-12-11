package dev.victorc.sunup.core.designsystem.components.pip

/**
 * Everything about Pip that moves, as in the Rive file. [rest] is the value as drawn there,
 * before any timeline runs. [still] is the value with reduced motion: null keeps the
 * animated value (face switches still happen), anything else replaces it, so with reduced
 * motion Pip holds still in each pose and only his face and arms change.
 *
 * Positions are in the Rive file's units (see [PipClips]); turns in radians.
 */
internal enum class PipProp(val rest: Float, val still: Float? = null) {
    // The whole of Pip: jump and squash, from the ground up.
    PIP_Y(0f, still = 0f),
    PIP_SCALE_X(1f, still = 1f),
    PIP_SCALE_Y(1f, still = 1f),

    // The body's sway, and the celebration spin (only that keys TWIRL, so it ends on a full turn).
    BODY_TURN(0f, still = 0f),
    TWIRL(0f, still = 0f),

    // Faces, shown and hidden by opacity.
    EYES_OPEN(1f),
    EYES_OPEN_X(0f, still = 0f),
    EYES_OPEN_SCALE_X(1f, still = 1f),
    EYES_OPEN_SCALE_Y(1f, still = 1f),
    MOUTH_SMILE(1f),
    EYES_SLEEPY(0f),
    YAWN(0f),
    YAWN_SCALE_X(1f, still = 1f),
    YAWN_SCALE_Y(1f, still = 1f),
    EYES_HAPPY(0f),
    MOUTH_OPEN(0f),
    MOUTH_OPEN_Y(10f),
    MOUTH_OPEN_SCALE_X(1f),
    MOUTH_OPEN_SCALE_Y(1f),
    EYES_WINCE(0f),
    MOUTH_BRAVE(0f),
    SWEAT(0f),
    SWEAT_Y(-12f, still = -12f),

    // The scalloped edge: a pose scale, and a slow endless turn.
    RAYS_SCALE_X(1f, still = 1f),
    RAYS_SCALE_Y(1f, still = 1f),
    RAYS_TURN(0f, still = 0f),

    // The sleepy Zs. With reduced motion all three show, still.
    ZZZ(0f),
    Z1_Y(0f, still = 0f),
    Z1(0f, still = 1f),
    Z2_Y(-4f, still = -4f),
    Z2(0f, still = 1f),
    Z3_Y(-8f, still = -8f),
    Z3(0f, still = 1f),

    // Sparkles (correct, wake-up). Not shown with reduced motion.
    SPARKLES(0f, still = 0f),
    SPARKLES_SCALE_X(0.3f, still = 1f),
    SPARKLES_SCALE_Y(0.3f, still = 1f),
    SPARKLES_TURN(0f, still = 0f),

    // Hanging arms, turned at the shoulder.
    ARM_LEFT(1f),
    ARM_LEFT_TURN(0f, still = 0f),
    ARM_RIGHT(1f),
    ARM_RIGHT_TURN(0f, still = 0f),

    // Arms drawn over the face: the cheek (wrong) and the hug (poke).
    HAND_FRONT_LEFT(0f),
    HAND_FRONT_LEFT_X(-45f),
    HAND_FRONT_LEFT_Y(45f),
    HAND_FRONT_LEFT_TURN(2.9f),
    HAND_FRONT_LEFT_SCALE_X(1f),
    HAND_FRONT_RIGHT(0f),
    HAND_FRONT_RIGHT_TURN(-2.05f),

    // Raised arms; turn 0 is the sheet's celebration pose.
    ARM_UP_LEFT(0f),
    ARM_UP_LEFT_TURN(0f, still = 0f),
    ARM_UP_RIGHT(0f),
    ARM_UP_RIGHT_TURN(0f, still = 0f),

    // Confetti (celebrate). Not shown with reduced motion.
    CONFETTI(0f, still = 0f),
    CONFETTI_SCALE_X(0.5f, still = 1f),
    CONFETTI_SCALE_Y(0.5f, still = 1f),
    CONFETTI_Y(236f, still = 236f),
    CONFETTI_TURN(0f, still = 0f),
}
