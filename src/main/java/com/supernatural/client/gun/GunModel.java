package com.supernatural.client.gun;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Рухома модель зброї: кістки з файлу .geo.json і ключові кадри з .animation.json (формат Bedrock,
 * файли з Just Enough Guns). Тут лише математика без класів гри. Координати — у блоках, дуло дивиться у -Z.
 */
public final class GunModel {
    /** Кістки обвісів, яких у моді немає. */
    private static final Set<String> HIDDEN = Set.of("silencer", "makeshift_stock", "MakeshiftStock", "extended_mag",
            "drum_mag", "light_grip", "vertical_grip", "angled_grip", "attachment_bone");

    public static final class Quad {
        public final Vector3f[] pos = new Vector3f[4];
        public final float[] u = new float[4], v = new float[4];
        public Vector3f normal;
    }

    public static final class Bone {
        public final String name;
        /** Точка обертання в пікселях моделі. */
        public float pivotX, pivotY, pivotZ;
        float rotX, rotY, rotZ;
        public final List<Quad> quads = new ArrayList<>();
        final List<Bone> children = new ArrayList<>();

        Bone(String name) {
            this.name = name;
        }

        public boolean isArm() {
            return name.endsWith("left_arm") || name.endsWith("right_arm");
        }
    }

    private record Key(float time, float[] value, String easing, Float arg) {
    }

    private static final class Track {
        List<Key> rotation = List.of(), position = List.of(), scale = List.of();
    }

    public static final class Animation {
        /** Тривалість у секундах; 0 — нерухома поза. */
        public float length;
        final Map<String, Track> tracks = new HashMap<>();
    }

    public interface Visitor {
        void visit(Bone bone, Matrix4f transform);
    }

    private final List<Bone> roots = new ArrayList<>();
    private final Map<String, Animation> animations = new HashMap<>();

    public GunModel(Reader geo, Reader anim) {
        readGeometry(JsonParser.parseReader(geo).getAsJsonObject());
        readAnimations(JsonParser.parseReader(anim).getAsJsonObject());
    }

    public Animation animation(String name) {
        return animations.get(name);
    }

    // ---------- поза ----------
    /** Обходить видимі кістки в позі анімації на момент time (секунди). */
    public void visit(Animation animation, float time, Visitor visitor) {
        for (Bone b : roots) visit(b, new Matrix4f(), animation, time, visitor);
    }

    private static void visit(Bone b, Matrix4f parent, Animation animation, float time, Visitor visitor) {
        if (HIDDEN.contains(b.name)) return;
        Matrix4f m = new Matrix4f(parent);
        float rx = b.rotX, ry = b.rotY, rz = b.rotZ;
        Track t = animation == null ? null : animation.tracks.get(b.name);
        float[] scale = null;
        if (t != null) {
            float[] p = sample(t.position, time);
            if (p != null) m.translate(-p[0] / 16f, p[1] / 16f, p[2] / 16f);
            float[] r = sample(t.rotation, time);
            if (r != null) {
                rx -= (float) Math.toRadians(r[0]);
                ry -= (float) Math.toRadians(r[1]);
                rz += (float) Math.toRadians(r[2]);
            }
            scale = sample(t.scale, time);
        }
        m.translate(b.pivotX / 16f, b.pivotY / 16f, b.pivotZ / 16f);
        m.rotateZ(rz).rotateY(ry).rotateX(rx);
        if (scale != null) m.scale(scale[0], scale[1], scale[2]);
        m.translate(-b.pivotX / 16f, -b.pivotY / 16f, -b.pivotZ / 16f);
        visitor.visit(b, m);
        for (Bone c : b.children) visit(c, m, animation, time, visitor);
    }

    private static float[] sample(List<Key> keys, float time) {
        if (keys.isEmpty()) return null;
        Key prev = keys.get(0);
        if (time <= prev.time) return prev.value;
        for (int i = 1; i < keys.size(); i++) {
            Key k = keys.get(i);
            if (time < k.time) {
                float f = ease(k.easing, k.arg, (time - prev.time) / (k.time - prev.time));
                float[] out = new float[3];
                for (int j = 0; j < 3; j++) out[j] = prev.value[j] + (k.value[j] - prev.value[j]) * f;
                return out;
            }
            prev = k;
        }
        return prev.value;
    }

    private static float ease(String name, Float arg, float t) {
        if (name == null || name.equals("linear")) return t;
        boolean inOut = name.startsWith("easeInOut"), out = !inOut && name.startsWith("easeOut");
        String curve = name.substring(inOut ? 9 : out ? 7 : 6);
        if (inOut) return t < 0.5f ? curve(curve, arg, t * 2) / 2 : 1 - curve(curve, arg, 2 - t * 2) / 2;
        return out ? 1 - curve(curve, arg, 1 - t) : curve(curve, arg, t);
    }

    private static float curve(String name, Float arg, float t) {
        return switch (name) {
            case "Sine" -> 1 - (float) Math.cos(t * Math.PI / 2);
            case "Quad" -> t * t;
            case "Cubic" -> t * t * t;
            case "Quart" -> t * t * t * t;
            case "Quint" -> t * t * t * t * t;
            case "Expo" -> (float) Math.pow(2, 10 * (t - 1));
            case "Circ" -> 1 - (float) Math.sqrt(Math.max(0, 1 - t * t));
            case "Back" -> {
                float n = 1.70158f * (arg == null ? 1 : arg);
                yield t * t * ((n + 1) * t - n);
            }
            case "Elastic" -> {
                double c = Math.cos(t * Math.PI / 2);
                yield (float) (1 - c * c * c * Math.cos(t * (arg == null ? 1 : arg) * Math.PI));
            }
            case "Bounce" -> {
                float n = arg == null ? 0.5f : arg;
                float a = 121f / 16 * t * t;
                float b = 121f / 4 * n * sq(t - 6f / 11) + 1 - n;
                float c = 121f * n * n * sq(t - 9f / 11) + 1 - n * n;
                float d = 484f * n * n * n * sq(t - 10.5f / 11) + 1 - n * n * n;
                yield Math.min(Math.min(a, b), Math.min(c, d));
            }
            default -> t;
        };
    }

    private static float sq(float x) {
        return x * x;
    }

    // ---------- читання файлів ----------
    private void readGeometry(JsonObject root) {
        JsonObject geo = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject desc = geo.getAsJsonObject("description");
        float texW = desc.get("texture_width").getAsFloat(), texH = desc.get("texture_height").getAsFloat();
        Map<String, Bone> byName = new LinkedHashMap<>();
        Map<Bone, String> parents = new LinkedHashMap<>();
        for (JsonElement e : geo.getAsJsonArray("bones")) {
            JsonObject o = e.getAsJsonObject();
            Bone b = new Bone(o.get("name").getAsString());
            float[] p = vec(o.get("pivot")), r = vec(o.get("rotation"));
            b.pivotX = -p[0];
            b.pivotY = p[1];
            b.pivotZ = p[2];
            b.rotX = (float) Math.toRadians(-r[0]);
            b.rotY = (float) Math.toRadians(-r[1]);
            b.rotZ = (float) Math.toRadians(r[2]);
            if (o.has("cubes") && !b.isArm()) {
                for (JsonElement c : o.getAsJsonArray("cubes")) readCube(c.getAsJsonObject(), b, texW, texH);
            }
            byName.put(b.name, b);
            parents.put(b, o.has("parent") ? o.get("parent").getAsString() : null);
        }
        parents.forEach((b, parent) -> {
            Bone p = parent == null ? null : byName.get(parent);
            (p == null ? roots : p.children).add(b);
        });
    }

    private static void readCube(JsonObject o, Bone bone, float texW, float texH) {
        float[] or = vec(o.get("origin")), s = vec(o.get("size")), p = vec(o.get("pivot")), r = vec(o.get("rotation"));
        float inflate = o.has("inflate") ? o.get("inflate").getAsFloat() : 0;
        float x0 = -(or[0] + s[0]) - inflate, x1 = -or[0] + inflate;
        float y0 = or[1] - inflate, y1 = or[1] + s[1] + inflate;
        float z0 = or[2] - inflate, z1 = or[2] + s[2] + inflate;
        Matrix4f m = new Matrix4f()
                .translate(-p[0], p[1], p[2])
                .rotateZ((float) Math.toRadians(r[2]))
                .rotateY((float) Math.toRadians(-r[1]))
                .rotateX((float) Math.toRadians(-r[0]))
                .translate(p[0], -p[1], -p[2]);
        for (Map.Entry<String, JsonElement> f : o.getAsJsonObject("uv").entrySet()) {
            // порядок вершин: зліва згори, справа згори, справа знизу, зліва знизу (якщо дивитися на грань ззовні)
            float[][] c = switch (f.getKey()) {
                case "north" -> new float[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
                case "south" -> new float[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
                case "west" -> new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
                case "east" -> new float[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
                case "up" -> new float[][]{{x1, y1, z1}, {x0, y1, z1}, {x0, y1, z0}, {x1, y1, z0}};
                default -> new float[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}, {x1, y0, z1}};
            };
            Vector3f n = switch (f.getKey()) {
                case "north" -> new Vector3f(0, 0, -1);
                case "south" -> new Vector3f(0, 0, 1);
                case "west" -> new Vector3f(-1, 0, 0);
                case "east" -> new Vector3f(1, 0, 0);
                case "up" -> new Vector3f(0, 1, 0);
                default -> new Vector3f(0, -1, 0);
            };
            JsonObject uv = f.getValue().getAsJsonObject();
            JsonArray a = uv.getAsJsonArray("uv"), b = uv.getAsJsonArray("uv_size");
            float u0 = a.get(0).getAsFloat() / texW, v0 = a.get(1).getAsFloat() / texH;
            float u1 = u0 + b.get(0).getAsFloat() / texW, v1 = v0 + b.get(1).getAsFloat() / texH;
            float[] us = {u0, u1, u1, u0}, vs = {v0, v0, v1, v1};
            int turn = uv.has("uv_rotation") ? uv.get("uv_rotation").getAsInt() / 90 : 0;
            Quad q = new Quad();
            for (int i = 0; i < 4; i++) {
                q.pos[i] = m.transformPosition(new Vector3f(c[i])).div(16);
                q.u[i] = us[(i - turn + 4) % 4];
                q.v[i] = vs[(i - turn + 4) % 4];
            }
            q.normal = m.transformDirection(n).normalize();
            bone.quads.add(q);
        }
    }

    private void readAnimations(JsonObject root) {
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("animations").entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            Animation a = new Animation();
            a.length = o.has("animation_length") ? o.get("animation_length").getAsFloat() : 0;
            if (o.has("bones")) {
                for (Map.Entry<String, JsonElement> be : o.getAsJsonObject("bones").entrySet()) {
                    JsonObject bo = be.getValue().getAsJsonObject();
                    Track t = new Track();
                    t.rotation = keys(bo.get("rotation"));
                    t.position = keys(bo.get("position"));
                    t.scale = keys(bo.get("scale"));
                    a.tracks.put(be.getKey(), t);
                }
            }
            animations.put(e.getKey(), a);
        }
    }

    private static List<Key> keys(JsonElement e) {
        if (e == null) return List.of();
        if (!e.isJsonObject() || e.getAsJsonObject().has("vector")) return List.of(key(0, e));
        List<Key> list = new ArrayList<>();
        for (Map.Entry<String, JsonElement> k : e.getAsJsonObject().entrySet()) {
            list.add(key(Float.parseFloat(k.getKey()), k.getValue()));
        }
        list.sort((a, b) -> Float.compare(a.time, b.time));
        return list;
    }

    private static Key key(float time, JsonElement e) {
        if (!e.isJsonObject()) return new Key(time, vec(e), null, null);
        JsonObject o = e.getAsJsonObject();
        JsonArray args = o.has("easingArgs") ? o.getAsJsonArray("easingArgs") : new JsonArray();
        Float arg = args.isEmpty() || args.get(0).isJsonNull() ? null : args.get(0).getAsFloat();
        return new Key(time, vec(o.get("vector")), o.has("easing") ? o.get("easing").getAsString() : null, arg);
    }

    private static float[] vec(JsonElement e) {
        if (e == null || e.isJsonNull()) return new float[3];
        if (e.isJsonPrimitive()) {
            float f = e.getAsFloat();
            return new float[]{f, f, f};
        }
        JsonArray a = e.getAsJsonArray();
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }
}
