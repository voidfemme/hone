# Porting SVG + Javascript to Kotlin

## Intro

- Use local/relative coordinate systems. Figure out what is a subcomponent of
  what, and make sure to define things relative to one another
- Use directory `hone-apparatus/`
- Don't translate Gemini's Javascript line by line. **Identify each function
  mechanically** then learn the Kotlin constructs needed to express that
  behavior.

## 1. The Desktop Setup

**Use Compose Multiplatform for Desktop with Kotlin/JVM.**

```text
hone/
├── hone/
├── hone-core/
├── inkcore/
└── hone-apparatus/
    ├── build.gradle.kts
    └── src/
        ├── commonMain/
        │   └── kotlin/
        │       └── dev/voidfemme/apparatus/
        │           ├── model/
        │           ├── geometry/
        │           ├── mechanics/
        │           └── input/
        └── jvmMain/
            └── kotlin/
                └── dev/voidfemme/apparatus/
                    └── DesktopMain.kt
```

## 2. Coordinate Systems

_Use 3 coordinate spaces, and make the conversions explicit_ (whatever that
means?)

A. **Apparatus-local Coordinates** - The red pivot is the origin: (0, 0). The
bars and triangle are described relative to it.
B. **Workspace Coordinates** - The apparatus has a position in the overall
drawing area. Anchors and workspace boundaries live here.
C. **Screen Coordinates** - Actual pixels in the Compose window. These are
affected by the canvas size and scaling.

## 3. Kotlin Concepts I'll need

| Kotlin syntax | What it does               | Where you'll use it          |
| ------------- | -------------------------- | ---------------------------- |
| `val`         | Read-only variable         | Constants, references        |
| `var`         | Mutable variable           | Animation state              |
| `fun`         | Declares a function        | Geometry and mechanics       |
| `data class`  | Named collection of values | Points, vectors, state       |
| `enum class`  | Fixed set of choices       | Apparatus states             |
| `when`        | Branching by value/type    | State-dependent behavior     |
| `if`          | Conditional logic          | Constraints                  |
| `List<T>`     | Collection of values       | Vertices, detents            |
| `private`     | Restricts visibility       | Internal implementation      |
| `null` / `?`  | Represents optional values | An anchor that may not exist |

**A few examples:**

```kotlin
data class Vec2(
    val x: Float,
    val y: Float
)

enum class ApparatusMode {
    STORAGE,
    FREE_CLOSED,
    FREE_DEPLOYED,
    ONE_ANCHOR,
    TWO_ANCHORS
}

fun distance(a: Vec2, b: Vec2): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    return kotlin.math.sqrt(dx * dx + dy * dy)
}
```

**A useful geometric vocabulary**
| Signature | Purpose | Built-in? |
| ------------------ | ------- | --------- |
| `fun sqrt(x: Double): Double` | Lengths and distances | Yes |
| `fun hypot(x: Double, y: Double): Double` | Distance from X/Y components | Yes |
| `fun atan2(y: Double, x: Double): Double` | Angle from a vector | Yes |
| `fun sin(x: Double): Double`, `fun cos(x: Double): Double` | Rotation and projection | Yes |
| `fun abs(x: Double)` | Absolute difference | Yes |
| `coerceIn()` (not implemented) | Clamp a value to a range| Yes |
| `dot()` (not implemented) | Dot product; projection and angle tests | No |
| `rotate()` (not implemented) | Rotate a vector | No |
| `normalize()` (not implemented) | Convert a vector to unit length | No |
| `lerp()` (not implemented)| Interpolate between two values | ? |

For the built-in functions, there are `Float` overloads

`coerceIn` is a little different. It's an extension function, meaning you call
it on the value you want to constrain:

```kotlin
fun <T: Comparable<T>> T.coerceIn(
    minimumValue: T,
    maximumValue: T
): T
```

For example:

```kotlin
val extension = requestedExtension.coerceIn(0f, maximumExtension)
```

## 3. How the coordinate hierarchy could work

```text
Apparatus
│
├── pivot: Vec2
│
├── orientation: Float
│
├── leftBar
│   ├── extension
│   └── anchor?
│
├── rightBar
│   ├── extension
│   └── anchor?
│
└── triangle
    ├── extension
    └── orientation
```

The pivot is the actual origin of the Apparatus. Bar endpoints, triangle
vertices, and other parts are derived from that origin.

There is one important exception: **anchors should be stored in workspace
coordinates**, because they are attached to the workspace, not to the moving
apparatus.

```text
localToWorld()
worldToLocal()
rotateVector()
calculateBarEndpoint()
calculateTriangleTip()
constrainToWorkspace()
solveSingleAnchor()
solveDoubleAnchor()
```

**Note: These are suggested names, not a required API.** Gippity likes names that
describe the geometric operation rather than the UI action.

## 4. Compose API Functions I'll Want to Recognize

**Compose** is the rendering and input framework.

| Compose API    | Purpose                      |
| -------------- | ---------------------------- |
| `Canvas { }`   | The drawing surface          |
| `drawLine()`   | Bars, measurement lines      |
| `drawCircle()` | Pivot                        |
| `drawRect()`   | Workspace and storage square |
| `drawPath()`   | Triangle                     |
| `rotate()`     | Drawing transformation       |
| `translate()`  | Drawing transformation       |
| `scale()`      | Drawing transformation       |

**For Input**:
| Compose API | Purpose |
| -------------- | ---------------------------- |
| `Modifier.pointerInput()` | Receive pointer input |
| `detectDragGestures()` | Basic mouse dragging |
| `awaitPointerEventScope()` | Inspect lower-level pointer events |
| `detectTapGestures()` | Clicks and taps |

**Do not distinguish between mouse, finger, and stylus behavior inside
`detectDragGestures()`**. That function should identify and forward input. The
mechanical engine should decide what that input means.

## 5. Physics Engine

**Kinematics**: Where is everything, given the current configuration? This
should be deterministic geometry.

**Dynamics**: How does the instrument move toward its target? This is where
velocity, inertia, damping, and resistance enter. We can start with a small
_numerical integrator_. (whatever that is)

## 6. Avoiding Physics Bugs

**Keep units consistent** - Choose one internal unit system. _Workspace units_,
with a fixed logical size, such as 1000 x 1500, and scale that to the available
canvas.

**Don't mix**:

- Screen pixels
- Density-independent pixels. (what exactly is this?)
- Workspace units (what exactly is this?)
- Degrees
- Radians

Convert at well-defined boundaries (whatever this means)

**Separate target positions from actual positions**. Distinguish:
| Value | Purpose |
| ----- | ------- |
| `targetPosition` | Where the mechanism is trying to go. |
| `position` | Where the mechanism currently is |
| `velocity` | How the mechanism is moving |

**Use a fixed simulation timestep**, 1/60th of a second, with an _accumulator_.
(whatever that is) Rendering can happen at a different frequency. This avoids a
whole family of frame-rate-dependent bugs.

## 7. Debug controls

- Forcing any apparatus state
- Setting bar extensions
- Selecting boundary anchors
- Setting triangle extension and angle
- Showing local and workspace coordinates
- Pausing the simulation
- Stepping forward by one physics frame
- Showing which gesture mode the engine selected

## 8. The Javascript Functions to convert

1. Configuration and Constants:

```javascript
const CFG = {
  barWidth: 10, // Tall, slender bar width
  barLength: 56, // Bars span y = -N to y = +N relative to pivot center
  barCenterOffsetY: 6, // Vertical offset of bar center relative to pivot (center y = +6)
  compactBarHalfSep: 21,
  openBarHalfSep: 25, // slightly widened when leaving storage
  pivotRadius: 7.5, // Delicate red pivot dot (r = 7.5, balanced between bars and triangle)
  triHalfBase: 10, // Base width = 20px (matches red circle proportions)
  triHeight: 22, // Base at y = +12, tip at y = +34 (flush with bar bottoms)
  triCompactOffsetY: 12, // Distance from pivot center to triangle base in compact state (2px gap below circle)
  triFreeBaseOffsetY: 20, // Distance from pivot center to triangle base when unfolded (ext = 0)
  retractedThreshold: 12, // Undecided parameter: bar extension separating closed vs deployed
  anchorReleaseThreshold: 10, // px pulled inward to release an anchored bar
  gestureThreshold: 10, // px before classifying triangle drag
  tangentRatio: 1.4, // tangential > 1.4 * radial => rotational
  detentMidThreshold: 60, // extension threshold: 4 -> 6 detents
  detentHighThreshold: 130, // extension threshold: 6 -> 12 detents
  storageSizeRatio: 0.14,
  storageMinSize: 72,
  storageMaxSize: 104,
  hysteresisMargin: 8, // px difference between entering and leaving storage
};

// Workspace inset bounds (computed on resize)
const ws = {
  x: 24,
  y: 24,
  w: 600,
  h: 600,
  right: 624,
  bottom: 624,
  storageSize: 80,
};
```

2. **Apparatus State Model**

```javascript
const state = {
  mode: "A", // 'A' | 'B' | 'B.1' | 'C' | 'D'
  // Pivot world position (also animated smoothly toward target)
  px: 64,
  py: 64,
  targetPx: 64,
  targetPy: 64,
  // Apparatus orientation (angle of the bar axis, 0 = horizontal bars left/right)
  angle: 0,
  targetAngle: 0,
  // Bars: 0 = left (-cos, -sin), 1 = right (+cos, +sin)
  bars: [
    { ext: 0, targetExt: 0, anchored: false, boundary: null, hx: 0, hy: 0 },
    { ext: 0, targetExt: 0, anchored: false, boundary: null, hx: 0, hy: 0 },
  ],
  // Triangle state
  triExt: 0, // extension beyond base offset
  targetTriExt: 0,
  triAngle: Math.PI / 2, // world angle (PI/2 downward)
  targetTriAngle: Math.PI / 2,
  // Unfold animation factor (0 = compact State A, 1 = fully unfolded)
  unfold: 0,
  targetUnfold: 0,
  // Stylus / input simulation
  simulateStylus: false,
  stylusDown: false,
  lastInkPt: null,
  // Active drag session
  drag: null,
};
```

3. **Geometry helpers**:

```javascript
const clamp = (v, min, max) => Math.max(min, Math.min(max, v));
const hypot = Math.hypot;

function normalizeAngle(a) {
  // set the angle within the normalized angle of the unit circle
  while (a > Math.PI) a -= Math.PI * 2;
  while (a < -Math.PI) a += Math.PI * 2;
  return a;
}

function lerp(a, b, t) {
  // Linear Interpolation
  return a + (b - a) * t;
}

function lerpAngle(a, b, t) {
  // Linear Interpolation of angles
  const diff = normalizeAngle(b - a);
  return a + diff * t;
}

function isInsideStorage(x, y, margin = 0) {
  // s is the size of the device during storage plus the margin.
  const s = ws.storageSize + margin;
  // return true if:
  //      x is greater than or equalto ws.x
  //      x is less than or equal to ws.x + s
  //      y greater than or equal to ws.y
  //      y is less than or equal to ws.y + s
  return x >= ws.x && x <= ws.x + s && y >= ws.y && y <= ws.y + s;
}
```

## 9. Functions to define on Vec2

| Function     | Suggested signature                     |
| ------------ | --------------------------------------- |
| `length`     | `fun length(): Float`                   |
| `distanceTo` | `fun distanceTo(other: Vec2): Float`    |
| `dot`        | `fun dot(other: Vec2): Float`           |
| `normalized` | `fun normalized(): Vec2`                |
| `rotate`     | `fun rotate(radians: Float): Vec2`      |
| `lerp`       | `fun lerp(other: Vec2, t: Float): Vec2` |
| `angleTo`    | `fun angleTo(other: Vec2): Float`       |

**Dot product**:

```text
a_b = (a_x * b_x) + (a_y * b_y)
```

Useful for finding how much one vector points in the direction of another. This
will be particularly useful for gesture classification and projecting movement
onto a bar's axis.

**Normalization**:

```text
v(hat) = v / |v|
```

Turns a vector into a vector of length 1 while preserving its direction

**Rotation**

```text
x' = x * cos(θ) - y * sin(θ)
y' = x * sin(θ) + y * cos(θ)
```

**Linear Interpolation (`lerp`)**

```text
a + (b - a)t
```

Where `t = 0` gives you `a`, and `t = 1` gives you `b`. Values between them give
you intermediate positions. It's useful for animation, although I wouldn't use
it as a substitute for your actual mechanical simulation.

## 10. Coordinate representations for every shape

1. **Where am I relative to the apparatus?** - local coordinates
2. **Where am I in the workspace?** - workspace coordinates
3. **Where should I appear on the screen?** - screen coordinates.

Imagine the pivot is at workspace position (500, 750). The triangle's tip might
be at local position (0, 120). If the apparatus has not rotated, its workspace
position is:

```text
(500, 750) + (0, 120) = (500, 870)

  500     750
+   0   + 120
-----   -----
  500     870
```

If the apparatus rotates, that local point rotates around the pivot before being
translated into workspace coordinates.

**The Transformation Chain**

The general transformation is:

**local** -(rotation)-> **rotated local** -(translation)-> **workspace** -(viewport)-> **screen**

In code, this suggests a few small, explicit functions:

- `localToWorkspace(point)`
- `workspaceToLocal(point)`
- `workspaceToScreen(point)`
- `screenToWorkspace(point)`

I might eventually have types resembling:

- `LocalPoint`
- `WorkspacePoint`
- `ScreenPoint`

All three could contain an `x` and `y`, but distinct types would make it harder
to accidentally pass a screen position into a function expecting workspace
coordinates.

## Final Notes

Make red dot enlarge when pulling it out of storage area.
