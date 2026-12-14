"""Runs OptiCore's real composite fragment shader on a software OpenGL context and checks the shadows it draws.

A ground plane and a box are rendered from a camera; a shadow map is rendered from the sun with the matrices
OptiCore's Java code produces; then FullscreenCompositeSources.FRAGMENT shades the scene. Every visible ground
pixel is compared with an independent ray-vs-box test. See README.md for setup and the failure controls.
"""
import os, pathlib, subprocess, sys, tempfile
import numpy as np, moderngl

ROOT = pathlib.Path(__file__).resolve().parents[2]
CLASSES = os.environ.get("OPTICORE_TEST_CLASSES", str(ROOT / "build" / "cache-test-classes"))
DUMP_DIR = tempfile.mkdtemp(prefix="opticore-dump-")

RES = 2048; HALF = 96.0; NEAR = 1.0; FAR = 1.0 + 2.0 * HALF + 384.0
W, H = 640, 360
STRENGTH = 0.5

def lookat(eye, target, up=(0, 1, 0)):
    f = np.array(target, float) - np.array(eye, float); f /= np.linalg.norm(f)
    s = np.cross(f, up); s /= np.linalg.norm(s); u = np.cross(s, f)
    M = np.eye(4); M[0, :3] = s; M[1, :3] = u; M[2, :3] = -f
    M[:3, 3] = -M[:3, :3] @ np.array(eye, float)
    return M

def perspective(fovy_deg, aspect, n, f):
    t = 1.0 / np.tan(np.radians(fovy_deg) / 2)
    M = np.zeros((4, 4)); M[0, 0] = t / aspect; M[1, 1] = t
    M[2, 2] = (f + n) / (n - f); M[2, 3] = 2 * f * n / (n - f); M[3, 2] = -1
    return M

def colmajor(M): return [float(x) for x in M.T.flatten()]
def from_colmajor(v): return np.array(v, float).reshape(4, 4).T

def box_triangles(lo, hi):
    x0, y0, z0 = lo; x1, y1, z1 = hi
    c = [(x0,y0,z0),(x1,y0,z0),(x1,y1,z0),(x0,y1,z0),(x0,y0,z1),(x1,y0,z1),(x1,y1,z1),(x0,y1,z1)]
    faces = [(0,1,2,3),(5,4,7,6),(4,0,3,7),(1,5,6,2),(3,2,6,7),(4,5,1,0)]
    tris = []
    for a, b, c2, d in faces:
        tris += [c[a], c[b], c[c2], c[a], c[c2], c[d]]
    return np.array(tris, float)

def ray_hits_box(points, direction, lo, hi):
    """Slab test for rays points + t*direction, t > 0, vectorised over points (N,3)."""
    tmin = np.full(len(points), 1e-6); tmax = np.full(len(points), np.inf)
    for axis in range(3):
        d = direction[axis]
        if abs(d) < 1e-12:
            inside = (points[:, axis] >= lo[axis]) & (points[:, axis] <= hi[axis])
            tmax = np.where(inside, tmax, -np.inf)
        else:
            t1 = (lo[axis] - points[:, axis]) / d; t2 = (hi[axis] - points[:, axis]) / d
            tmin = np.maximum(tmin, np.minimum(t1, t2)); tmax = np.minimum(tmax, np.maximum(t1, t2))
    return tmax >= tmin

def run(ctx, P, label):
    P = np.array(P, float)
    to_sun = np.array([0.5, 0.8, 0.2]); to_sun /= np.linalg.norm(to_sun)
    ground_y = P[1] - 7.0
    box_lo = np.array([P[0] + 4, ground_y, P[2] - 2]); box_hi = np.array([P[0] + 8, ground_y + 6, P[2] + 2])
    ground = np.array([[P[0]-60,ground_y,P[2]-60],[P[0]+60,ground_y,P[2]-60],[P[0]+60,ground_y,P[2]+60],
                       [P[0]-60,ground_y,P[2]-60],[P[0]+60,ground_y,P[2]+60],[P[0]-60,ground_y,P[2]+60]], float)
    tris = np.vstack([ground, box_triangles(box_lo, box_hi)])
    ground_only = ground
    lo_hi = (box_lo, box_hi)

    # Camera at P looking at the area just in front of the box, with view-bob translation baked in.
    V = lookat((0, 0, 0), (box_lo + box_hi) / 2 - P + np.array([-3.0, -2.0, 0.0]))
    bob = np.eye(4); bob[:3, 3] = (0.21, -0.37, 0.05)
    MV = bob @ V
    PR = perspective(70.0, W / H, 0.05, 512.0)

    stdin = " ".join(map(str, colmajor(MV) + colmajor(PR))) + f" {P[0]} {P[1]} {P[2]} {to_sun[0]} {to_sun[1]} {to_sun[2]} {HALF} {NEAR} {FAR} {RES}\n"
    out = subprocess.run(["java", "-cp", CLASSES + os.pathsep + DUMP_DIR, "Dump"],
                         input=stdin, capture_output=True, text=True)
    if out.returncode != 0: print(out.stderr); sys.exit(2)
    d = {}; frag = []; vert = []; mode = None
    for line in out.stdout.splitlines():
        if line in ("FRAGMENT_BEGIN", "VERTEX_BEGIN"): mode = line.split("_")[0]; continue
        if line in ("FRAGMENT_END", "VERTEX_END"): mode = None; continue
        if mode == "FRAGMENT": frag.append(line)
        elif mode == "VERTEX": vert.append(line)
        elif line and not line.startswith("Picked up"):
            k, *v = line.split(); d[k] = [float(x) for x in v]
    snapped_center = np.array(d["SNAPPED_CENTER"]); shadow_proj = from_colmajor(d["SHADOW_PROJ"])
    snapped_view = from_colmajor(d["SNAPPED_VIEW"])
    sampling_vp = d["SAMPLING_VP"]; view_inv = d["VIEW_INVERSE"]; proj_inv = d["PROJ_INVERSE"]; params = d["PARAMS"]

    if os.environ.get("MUTATE") == "shift":      # control: pretend the player is 1 block east of where the matrices assume
        T = np.eye(4); T[0, 3] = 1.0
        sampling_vp = colmajor(from_colmajor(sampling_vp) @ T)
    if os.environ.get("MUTATE") == "absolute":   # control: the original bug, feeding positions through an absolute-coordinate view
        sampling_vp = colmajor(shadow_proj @ from_colmajor(d["ABSOLUTE_VIEW"]))
    simple_v = "#version 330\nin vec3 in_pos; uniform mat4 uMVP; void main(){ gl_Position = uMVP * vec4(in_pos,1.0); }"
    simple_f = "#version 330\nout vec4 c; void main(){ c = vec4(0.8,0.8,0.8,1.0); }"
    prog = ctx.program(vertex_shader=simple_v, fragment_shader=simple_f)

    def draw(fbo, mvp, rel_origin, size):
        verts = (tris - rel_origin).astype("f4")
        vbo = ctx.buffer(verts.tobytes()); vao = ctx.vertex_array(prog, [(vbo, "3f", "in_pos")])
        fbo.use(); ctx.viewport = (0, 0) + size
        ctx.enable(moderngl.DEPTH_TEST); ctx.disable(moderngl.CULL_FACE)
        fbo.clear(0.0, 0.0, 0.0, 1.0, depth=1.0)
        prog["uMVP"].write(np.array(mvp.T, "f4").tobytes()); vao.render(moderngl.TRIANGLES)

    # Shadow map: depth only, positions relative to the snapped centre (what ChunkOffset provides in game).
    shadow_tex = ctx.depth_texture((RES, RES)); shadow_tex.compare_func = ""
    shadow_tex.filter = (moderngl.NEAREST, moderngl.NEAREST); shadow_tex.repeat_x = False; shadow_tex.repeat_y = False
    if os.environ.get("ENTITY_PATH"):
        # The ground is drawn as terrain; the box goes through OptiCore's entity shader and ShadowBoxMesh with
        # front-face culling on, as ShadowPass sets it up in the game.
        shadow_fbo = ctx.framebuffer(depth_attachment=shadow_tex)
        full = tris; tris = ground_only
        draw(shadow_fbo, shadow_proj @ snapped_view, snapped_center, (RES, RES))
        tris = full
        box = np.concatenate([lo_hi[0], lo_hi[1], snapped_center])
        mesh_out = subprocess.run(["java", "-cp", CLASSES + os.pathsep + DUMP_DIR, "DumpMesh"],
                                  input=" ".join(map(repr, box.tolist())), capture_output=True, text=True)
        if mesh_out.returncode != 0: print(mesh_out.stderr); sys.exit(2)
        mesh = None; ev = []; ef = []; mode = None
        for line in mesh_out.stdout.splitlines():
            if line.startswith("MESH "): mesh = np.array([float(x) for x in line.split()[1:]], "f4")
            elif line in ("VERTEX_BEGIN", "FRAGMENT_BEGIN"): mode = line.split("_")[0]
            elif line in ("VERTEX_END", "FRAGMENT_END"): mode = None
            elif mode == "VERTEX": ev.append(line)
            elif mode == "FRAGMENT": ef.append(line)
        entity_prog = ctx.program(vertex_shader="\n".join(ev), fragment_shader="\n".join(ef))
        entity_prog["uShadowViewProjection"].write(np.array((shadow_proj @ snapped_view).T, "f4").tobytes())
        entity_vao = ctx.vertex_array(entity_prog, [(ctx.buffer(mesh.tobytes()), "3f", "Position")])
        shadow_fbo.use(); ctx.viewport = (0, 0, RES, RES)
        ctx.enable(moderngl.DEPTH_TEST); ctx.enable(moderngl.CULL_FACE); ctx.cull_face = "front"
        if os.environ.get("MUTATE") != "nobox":   # control: without the box the shadow must be missing
            entity_vao.render(moderngl.TRIANGLES)
        ctx.disable(moderngl.CULL_FACE)
    else:
        draw(ctx.framebuffer(depth_attachment=shadow_tex), shadow_proj @ snapped_view, snapped_center, (RES, RES))

    # Scene: colour + depth, positions relative to the camera (as vanilla draws them).
    color_tex = ctx.texture((W, H), 4); scene_depth = ctx.depth_texture((W, H)); scene_depth.compare_func = ""
    scene_depth.filter = (moderngl.NEAREST, moderngl.NEAREST)
    draw(ctx.framebuffer([color_tex], scene_depth), PR @ MV, P, (W, H))

    comp = ctx.program(vertex_shader="\n".join(vert), fragment_shader="\n".join(frag))
    def composite(strength):
        out_tex = ctx.texture((W, H), 4); fbo = ctx.framebuffer([out_tex]); fbo.use(); ctx.viewport = (0, 0, W, H)
        ctx.disable(moderngl.DEPTH_TEST)
        color_tex.use(0); scene_depth.use(1); shadow_tex.use(2)
        for name, val in (("uSceneColor", 0), ("uSceneDepth", 1), ("uShadowMap", 2)): comp[name].value = val
        for name, val in (("uWarmth", 0.0), ("uFogStrength", 0.0), ("uFogStart", 48.0), ("uFogEnd", 192.0),
                          ("uExposure", 1.0), ("uContrast", 1.0), ("uSaturation", 1.0)): comp[name].value = val
        comp["uFogColor"].value = (0.0, 0.0, 0.0)
        comp["uInverseProjection"].write(np.array(proj_inv, "f4").tobytes())
        comp["uViewInverse"].write(np.array(view_inv, "f4").tobytes())
        comp["uShadowViewProjection"].write(np.array(sampling_vp, "f4").tobytes())
        comp["uSunDirection"].value = tuple(to_sun)
        comp["uShadowParams"].value = (params[0], params[1], params[2], strength)
        ctx.vertex_array(comp, []).render(moderngl.TRIANGLES, vertices=3)
        return np.frombuffer(out_tex.read(), np.uint8).reshape(H, W, 4)[:, :, 0].astype(float) / 255.0

    lit_base = composite(0.0); shaded = composite(STRENGTH)
    depth = np.frombuffer(scene_depth.read(), "f4").reshape(H, W).astype(float)

    # Ground truth: rebuild each pixel's world position in double precision, then ray-test against the box.
    ys, xs = np.mgrid[0:H, 0:W]
    ndc = np.stack([(xs + 0.5) / W * 2 - 1, (ys + 0.5) / H * 2 - 1, depth * 2 - 1, np.ones_like(depth)], -1)
    view_pos = ndc @ np.linalg.inv(PR).T; view_pos /= view_pos[..., 3:4]
    rel = view_pos @ np.linalg.inv(MV).T; world = rel[..., :3] + P
    is_ground = (depth < 1.0) & (np.abs(world[..., 1] - ground_y) < 0.02)
    pts = world[is_ground]
    verdict = np.ones(len(pts), bool)
    for dx, dz in ((0.4, 0), (-0.4, 0), (0, 0.4), (0, -0.4), (0, 0)):
        verdict &= (ray_hits_box(pts + np.array([dx, 0, dz]), to_sun, box_lo, box_hi) ==
                    ray_hits_box(pts, to_sun, box_lo, box_hi))
    expected_shadow = ray_hits_box(pts, to_sun, box_lo, box_hi)
    ratio = shaded[is_ground] / np.maximum(lit_base[is_ground], 1e-6)
    robust = verdict  # points whose neighbours (+-0.4 blocks) agree: away from the penumbra
    shadowed_seen = ratio < 0.75; lit_seen = ratio > 0.9
    wrong = robust & ((expected_shadow & ~shadowed_seen) | (~expected_shadow & ~lit_seen))
    n_robust = int(robust.sum()); n_shadow = int((robust & expected_shadow).sum()); n_wrong = int(wrong.sum())
    print(f"[{label}] P=({P[0]:g},{P[1]:g},{P[2]:g}) snapped centre=({snapped_center[0]:.3f},{snapped_center[1]:.3f},{snapped_center[2]:.3f})")
    print(f"    ground pixels checked: {n_robust}, of which expected in shadow: {n_shadow}, wrong: {n_wrong}")
    sh = ratio[robust & expected_shadow]; li = ratio[robust & ~expected_shadow]
    if len(sh) and len(li): print(f"    mean brightness ratio  in shadow: {sh.mean():.3f}  lit: {li.mean():.3f}  (strength {STRENGTH})")
    return n_robust, n_shadow, n_wrong

if __name__ == "__main__":
    for java_file in ("Dump.java", "DumpMesh.java"):
        subprocess.run(["javac", "-cp", CLASSES, "-d", DUMP_DIR, str(pathlib.Path(__file__).with_name(java_file))], check=True)
    ctx = moderngl.create_standalone_context(backend="egl", require=330)
    print("GL:", ctx.info["GL_RENDERER"])
    failed = False
    for label, P in (("origin", (0.0, 70.0, 0.0)), ("1234 away", (1234.5, 70.0, -987.25)), ("300k away", (-300000.75, 90.0, 250000.5))):
        n, s, w = run(ctx, P, label)
        if n < 1000 or s < 100 or w > 0.01 * n: failed = True; print("    -> FAIL")
        else: print("    -> ok")
    sys.exit(1 if failed else 0)
