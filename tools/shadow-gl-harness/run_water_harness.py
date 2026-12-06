"""Runs OptiCore's real composite fragment shader on software OpenGL and checks its water reflections.

Scene: an opaque ground plane, a tall red box, and a horizontal translucent "water" plane that is drawn after the
opaque geometry and writes depth (like vanilla water). The pre-water depth is captured after the opaque pass, exactly
as OptiCore does at RenderLevelStageEvent.AFTER_BLOCK_ENTITIES. For every visible water pixel the expected
reflection is computed independently (mirror the view ray, test it against the box). A pixel whose mirrored ray hits
the box must turn redder, one whose ray reaches the sky must turn toward the sky colour, and nothing that is not
water may change at all.
"""
import os, pathlib, subprocess, sys, tempfile
import numpy as np, moderngl
sys.path.insert(0, str(pathlib.Path(__file__).parent))
import run_shadow_harness as base

W, H = base.W, base.H
WATER_COLOR = (0.20, 0.35, 0.60); SKY = (0.10, 0.10, 0.90); BOX_COLOR = (0.90, 0.10, 0.10); GROUND_COLOR = (0.55, 0.55, 0.55)
REFLECT = (1.0, 64.0, 32.0, 1.5)   # strength, ray length, steps, thickness

def rays_hit_box(origins, directions, lo, hi):
    """Slab test with a separate direction per ray; t > 0 only."""
    with np.errstate(divide="ignore", invalid="ignore"):
        t1 = (lo - origins) / directions; t2 = (hi - origins) / directions
    parallel = np.abs(directions) < 1e-12
    inside = (origins >= lo) & (origins <= hi)
    tmin = np.where(parallel, np.where(inside, -np.inf, np.inf), np.minimum(t1, t2))
    tmax = np.where(parallel, np.where(inside, np.inf, -np.inf), np.maximum(t1, t2))
    near = np.maximum(tmin.max(axis=1), 1e-6); far = tmax.min(axis=1)
    return far >= near

def run(ctx, P, label):
    P = np.array(P, float)
    ground_y = P[1] - 7.0; water_y = ground_y + 3.0
    box_lo = np.array([P[0] + 10, ground_y, P[2] - 3]); box_hi = np.array([P[0] + 14, ground_y + 14, P[2] + 3])
    def quad(y, half):
        return np.array([[P[0]-half,y,P[2]-half],[P[0]+half,y,P[2]-half],[P[0]+half,y,P[2]+half],
                         [P[0]-half,y,P[2]-half],[P[0]+half,y,P[2]+half],[P[0]-half,y,P[2]+half]], float)
    ground, water, box = quad(ground_y, 60.0), quad(water_y, 28.0), base.box_triangles(box_lo, box_hi)

    V = base.lookat((0, 0, 0), np.array([6.0, water_y - P[1] - 0.5, 0.0]))
    bob = np.eye(4); bob[:3, 3] = (0.21, -0.37, 0.05)
    MV = bob @ V; PR = base.perspective(70.0, W / H, 0.05, 512.0)

    stdin = " ".join(map(str, base.colmajor(MV) + base.colmajor(PR))) + f" {P[0]} {P[1]} {P[2]} 0.5 0.8 0.2 96 1 481 2048\n"
    out = subprocess.run(["java", "-cp", base.CLASSES + os.pathsep + base.DUMP_DIR, "Dump"], input=stdin, capture_output=True, text=True)
    if out.returncode != 0: print(out.stderr); sys.exit(2)
    d = {}; frag = []; vert = []; mode = None
    for line in out.stdout.splitlines():
        if line in ("FRAGMENT_BEGIN", "VERTEX_BEGIN"): mode = line.split("_")[0]; continue
        if line in ("FRAGMENT_END", "VERTEX_END"): mode = None; continue
        if mode == "FRAGMENT": frag.append(line)
        elif mode == "VERTEX": vert.append(line)
        elif line and not line.startswith("Picked up"):
            k, *v = line.split(); d[k] = [float(x) for x in v]

    prog = ctx.program(vertex_shader="#version 330\nin vec3 in_pos; uniform mat4 uMVP; void main(){ gl_Position = uMVP * vec4(in_pos,1.0); }",
                       fragment_shader="#version 330\nuniform vec3 uColor; out vec4 c; void main(){ c = vec4(uColor,1.0); }")
    def draw(fbo, items, mvp, clear=True):
        fbo.use(); ctx.viewport = (0, 0, W, H); ctx.enable(moderngl.DEPTH_TEST); ctx.disable(moderngl.CULL_FACE)
        if clear: fbo.clear(0.0, 0.0, 0.0, 1.0, depth=1.0)
        prog["uMVP"].write(np.array(mvp.T, "f4").tobytes())
        for geom, color in items:
            vbo = ctx.buffer((geom - P).astype("f4").tobytes()); vao = ctx.vertex_array(prog, [(vbo, "3f", "in_pos")])
            prog["uColor"].value = color; vao.render(moderngl.TRIANGLES)

    def depth_tex():
        t = ctx.depth_texture((W, H)); t.compare_func = ""; t.filter = (moderngl.NEAREST, moderngl.NEAREST); return t
    opaque = [(ground, GROUND_COLOR), (box, BOX_COLOR)]
    pre_depth = depth_tex(); pre_color = ctx.texture((W, H), 4)
    draw(ctx.framebuffer([pre_color], pre_depth), opaque, PR @ MV)          # AFTER_BLOCK_ENTITIES capture
    scene_depth = depth_tex(); scene_color = ctx.texture((W, H), 4)
    draw(ctx.framebuffer([scene_color], scene_depth), opaque + [(water, WATER_COLOR)], PR @ MV)  # after translucent

    comp = ctx.program(vertex_shader="\n".join(vert), fragment_shader="\n".join(frag))
    def composite(strength):
        out_tex = ctx.texture((W, H), 4); fbo = ctx.framebuffer([out_tex]); fbo.use(); ctx.viewport = (0, 0, W, H); ctx.disable(moderngl.DEPTH_TEST)
        scene_color.use(0); scene_depth.use(1)
        # Failure controls: the harness must FAIL on these.
        (scene_depth if os.environ.get("MUTATE") == "nopre" else pre_depth).use(3)
        for n, v in (("uSceneColor", 0), ("uSceneDepth", 1), ("uPreWaterDepth", 3)): comp[n].value = v
        for n, v in (("uWarmth", 0.0), ("uFogStrength", 0.0), ("uFogStart", 48.0), ("uFogEnd", 192.0),
                     ("uExposure", 1.0), ("uContrast", 1.0), ("uSaturation", 1.0)): comp[n].value = v
        comp["uFogColor"].value = SKY
        for n, k in (("uInverseProjection", "PROJ_INVERSE"), ("uViewInverse", "VIEW_INVERSE"), ("uViewProjection", "SCENE_VP")):
            data = d[k]
            if os.environ.get("MUTATE") == "badvp" and k == "SCENE_VP": data = base.colmajor(PR)   # view matrix forgotten
            comp[n].write(np.array(data, "f4").tobytes())
        comp["uShadowParams"].value = (0.0, 0.0, 1.0, 0.0)   # shadows off in this test
        comp["uReflectParams"].value = (strength,) + REFLECT[1:]
        ctx.vertex_array(comp, []).render(moderngl.TRIANGLES, vertices=3)
        return np.frombuffer(out_tex.read(), np.uint8).reshape(H, W, 4)[:, :, :3].astype(float) / 255.0

    base_img = composite(0.0); refl_img = composite(REFLECT[0])
    if os.environ.get("SAVE_PNG"):
        from PIL import Image
        Image.fromarray((np.flipud(np.concatenate([base_img, refl_img], 1)) * 255).astype(np.uint8)).save(os.environ["SAVE_PNG"] + f"_{label.split()[0]}.png")
    depth = np.frombuffer(scene_depth.read(), "f4").reshape(H, W).astype(float)
    ys, xs = np.mgrid[0:H, 0:W]
    ndc = np.stack([(xs + 0.5) / W * 2 - 1, (ys + 0.5) / H * 2 - 1, depth * 2 - 1, np.ones_like(depth)], -1)
    vp = ndc @ np.linalg.inv(PR).T; vp /= vp[..., 3:4]
    rel = vp @ np.linalg.inv(MV).T; world = rel[..., :3] + P
    is_water = (depth < 1.0) & (np.abs(world[..., 1] - water_y) < 0.01)
    eroded = is_water.copy()
    for dy, dx in ((1,0),(-1,0),(0,1),(0,-1),(2,0),(-2,0),(0,2),(0,-2)): eroded &= np.roll(is_water, (dy, dx), (0, 1))
    delta_r = (refl_img - base_img)[..., 0]; changed = np.abs(refl_img - base_img).max(-1)

    pts = rel[eroded][:, :3]; wpts = world[eroded]
    view_dir = pts / np.linalg.norm(pts, axis=1, keepdims=True)
    mirrored = view_dir * np.array([1, -1, 1])
    def hits(offset): return rays_hit_box(wpts + offset, mirrored, box_lo, box_hi)
    expect = hits(np.zeros(3))
    stable = np.ones(len(wpts), bool)
    for off in ([0.3,0,0],[-0.3,0,0],[0,0,0.3],[0,0,-0.3]): stable &= (hits(np.array(off)) == expect)
    weight = np.clip(REFLECT[0] * (0.04 + 0.96 * (1 + view_dir[:, 1]) ** 5) * 2.0, 0, 1)   # cosTheta = -view_dir.y
    usable = stable & (weight > 0.12) & (wpts[:, 0] < P[0] + 40)
    dr = delta_r[eroded]
    seen_hit = dr > 0.03; seen_sky = dr < 0.012
    wrong_hit = int((usable & expect & ~seen_hit).sum()); wrong_sky = int((usable & ~expect & ~seen_sky).sum())
    n_hit = int((usable & expect).sum()); n_sky = int((usable & ~expect).sum())

    non_water = (depth < 1.0) & ~is_water
    leaked = float(changed[non_water].max()) if non_water.any() else 0.0
    print(f"[{label}] P=({P[0]:g},{P[1]:g},{P[2]:g})  water pixels: {int(is_water.sum())}")
    print(f"    box-reflection pixels: {n_hit} (wrong: {wrong_hit})   sky-reflection pixels: {n_sky} (wrong: {wrong_sky})")
    print(f"    largest change on any non-water pixel: {leaked:.5f}")
    ok = n_hit >= 300 and n_sky >= 300 and wrong_hit <= 0.02 * n_hit and wrong_sky <= 0.02 * n_sky and leaked < 1e-4
    print("    -> " + ("ok" if ok else "FAIL"))
    return ok

if __name__ == "__main__":
    subprocess.run(["javac", "-cp", base.CLASSES, "-d", base.DUMP_DIR, str(pathlib.Path(__file__).with_name("Dump.java"))], check=True)
    ctx = moderngl.create_standalone_context(backend="egl", require=330)
    print("GL:", ctx.info["GL_RENDERER"])
    results = [run(ctx, P, l) for l, P in (("origin", (0.0, 70.0, 0.0)), ("1234 away", (1234.5, 70.0, -987.25)), ("300k away", (-300000.75, 90.0, 250000.5)))]
    sys.exit(0 if all(results) else 1)
