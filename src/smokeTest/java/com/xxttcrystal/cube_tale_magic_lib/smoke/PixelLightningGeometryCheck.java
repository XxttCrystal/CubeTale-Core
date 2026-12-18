package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.api.effect.PixelLightning;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.PixelLightningRenderer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Focused offline geometry check; runs without a client, world, OpenGL context or integration smoke suite. */
public final class PixelLightningGeometryCheck {
    private static int checks;

    private PixelLightningGeometryCheck() {}

    public static void main(String[] args) throws Exception {
        PixelLightning style = new PixelLightning(List.of(new PixelLightning.Layer(0xC8E4FF, 1, 0),
                new PixelLightning.Layer(0x3C78FF, 0.28f, 0), new PixelLightning.Layer(0x204CFF, 0.1f, 0.5)));
        close(style.halfWidth(0), 1.0 / 32, "One-pixel core radius");
        close(style.halfWidth(1), 3.0 / 32, "Zero-gap first wrapper");
        close(style.halfWidth(2) - style.halfWidth(1), 1.5 / 16, "Independent half-pixel outer gap");
        require(style.layers().get(1).argb(1) == 0x473C78FF, "Layer colour and opacity");
        require(style.layers().get(1).argb(0.5f) == 0x243C78FF, "Shared fade multiplies per-layer opacity");
        require(style.layers().get(0).argb(0) == 0x00C8E4FF, "Fully invisible fade");
        List<Vec3> directions = List.of(new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, -1, 0),
                new Vec3(0, 0, -1), new Vec3(0.2, 0.98, 0.04).normalize(), new Vec3(-0.4, 0.3, 0.8).normalize());
        Vec3 start = new Vec3(-2.125, 3.5, 0.25);
        for (Vec3 direction : directions) {
            for (double length : new double[]{0.001, 0.123456789, 16.25, 2000.125}) {
                Vec3 end = start.add(direction.scale(length));
                for (int layer = 0; layer < style.layers().size(); layer++) {
                    List<Vec3> corners = style.corners(start, end, layer);
                    require(corners.size() == 8, "Eight corners for arbitrary length and orientation");
                    double half = style.halfWidth(layer), cap = half - PixelLightning.PIXEL / 2;
                    close(corners.get(0).distanceTo(corners.get(1)), 2 * half, "Square cross-section width");
                    close(corners.get(1).distanceTo(corners.get(2)), 2 * half, "Square cross-section height");
                    close(corners.get(0).distanceTo(corners.get(4)), length + 2 * cap, "Exact length and enclosing end caps");
                    Vec3 firstCentre = average(corners.subList(0, 4)), lastCentre = average(corners.subList(4, 8));
                    close(firstCentre.distanceTo(start.subtract(direction.scale(cap))), 0, "First endpoint stays pinned");
                    close(lastCentre.distanceTo(end.add(direction.scale(cap))), 0, "Last endpoint stays pinned");
                    close(corners.get(1).subtract(corners.get(0)).dot(direction), 0, "Width perpendicular to block axis");
                    close(corners.get(2).subtract(corners.get(1)).dot(direction), 0, "Height perpendicular to block axis");
                }
            }
        }
        require(style.corners(start, start, 0).isEmpty(), "Zero length emits no faces");
        require(style.corners(start, new Vec3(Double.NaN, 1, 0), 0).isEmpty(), "NaN endpoint emits no faces");
        require(style.corners(start, new Vec3(Double.POSITIVE_INFINITY, 1, 0), 0).isEmpty(), "Infinite endpoint emits no faces");
        reject(() -> new PixelLightning.Layer(0, Float.NaN, 0), "Reject NaN opacity");
        reject(() -> new PixelLightning.Layer(0, 1, Double.NaN), "Reject NaN gap");
        reject(() -> new PixelLightning.Layer(0, -0.1f, 0), "Reject negative opacity");
        reject(() -> new PixelLightning.Layer(0, 1, -1), "Reject negative gap");
        reject(() -> new PixelLightning(List.of()), "Reject missing core");
        List<PixelLightning.Layer> mutable = new ArrayList<>(style.layers());
        PixelLightning immutable = new PixelLightning(mutable);
        mutable.clear();
        require(immutable.layers().size() == 3, "Style owns an immutable layer snapshot");
        submittedVertices(style);
        if (args.length > 0) exportPreview(Path.of(args[0]), style);
        System.out.println("Pixel lightning focused geometry: " + checks + " checks passed.");
    }

    /** Compare the renderer's actual float output at the origin and near the world border. */
    private static void submittedVertices(PixelLightning style) {
        List<Vec3> vertices = new ArrayList<>();
        VertexConsumer consumer = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy, method, arguments) -> {
                    if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, arguments);
                    if (method.getName().equals("addVertex") && arguments.length == 3)
                        vertices.add(new Vec3((Float) arguments[0], (Float) arguments[1], (Float) arguments[2]));
                    return method.getReturnType() == VertexConsumer.class ? proxy : null;
                });
        List<Vec3> points = List.of(new Vec3(1, 2, 3), new Vec3(4, 2, 3));
        PixelLightningRenderer.draw(consumer, new Matrix4f(), Vec3.ZERO, points, style, 1);
        List<Vec3> baseline = List.copyOf(vertices);
        require(baseline.size() == 72, "All three layers submit six quads");
        for (double coordinate : new double[]{1048576, 29999980}) {
            vertices.clear();
            Vec3 offset = new Vec3(coordinate, 64, coordinate);
            PixelLightningRenderer.draw(consumer, new Matrix4f(), offset,
                    points.stream().map(p -> p.add(offset)).toList(), style, 1);
            require(vertices.equals(baseline), "Camera-relative float vertices retain one-pixel width far from origin");
        }
    }

    private static Vec3 average(List<Vec3> points) {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 point : points) sum = sum.add(point);
        return sum.scale(1.0 / points.size());
    }

    private static void exportPreview(Path file, PixelLightning style) throws Exception {
        // The preview consumes these actual API-generated corners; it does not reimplement the geometry.
        List<Vec3> path = List.of(new Vec3(0, 0, 0), new Vec3(0.7, 0.12, 0.03), new Vec3(1.1, -0.12, 0.07),
                new Vec3(1.8, 0.15, -0.04), new Vec3(2.2, -0.05, 0.02), new Vec3(3.1, 0.08, 0));
        StringBuilder json = new StringBuilder("{\"blocks\":[");
        boolean first = true;
        for (int layer = style.layers().size() - 1; layer >= 0; layer--)
            for (int i = 1; i < path.size(); i++) {
                if (!first) json.append(',');
                first = false;
                PixelLightning.Layer paint = style.layers().get(layer);
                json.append("{\"layer\":").append(layer).append(",\"rgb\":").append(paint.rgb())
                        .append(",\"opacity\":").append(paint.opacity()).append(",\"corners\":[");
                List<Vec3> corners = style.corners(path.get(i - 1), path.get(i), layer);
                for (int v = 0; v < corners.size(); v++) {
                    if (v > 0) json.append(',');
                    Vec3 p = corners.get(v);
                    json.append('[').append(p.x).append(',').append(p.y).append(',').append(p.z).append(']');
                }
                json.append("]}");
            }
        Files.writeString(file, json.append("]}").toString());
    }

    private static void close(double actual, double expected, String name) {
        require(Math.abs(actual - expected) < 1e-8, name + ": " + actual + " vs " + expected);
    }

    private static void reject(Runnable action, String name) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError(name);
    }

    private static void require(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        checks++;
    }
}
