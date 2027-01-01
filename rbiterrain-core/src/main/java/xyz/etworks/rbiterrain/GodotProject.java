// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;

/** A Godot 4 project with the land in it, a sky, a sun and a camera to fly about with: open it and press play. */
public final class GodotProject {
    private GodotProject() {}

    public static void write(TerrainModel m, Path dir, int points) throws IOException {
        Files.createDirectories(dir);
        Meshes.glb(m, dir.resolve("land.glb"), points);
        copy("fly.gd", dir);
        copy("land.gd", dir);
        ImageIO.write(Exports.preview(m, 256), "png", dir.resolve("icon.png").toFile());
        double size = Math.max(m.width, m.height) * m.cell, high = m.groundAt(0, 0) + size * 0.16;
        String name = m.name.replace("\\", "").replace("\"", "'").replaceAll("\\p{Cntrl}", " ");
        text(dir.resolve("project.godot"), "; A Godot 4 project, made by RBI Terrain.\nconfig_version=5\n\n[application]\n\nconfig/name=\"" + name + "\"\nrun/main_scene=\"res://main.tscn\"\n"
                + "config/features=PackedStringArray(\"4.2\")\nconfig/icon=\"res://icon.png\"\n\n[display]\n\nwindow/size/viewport_width=1280\nwindow/size/viewport_height=720\n");
        text(dir.resolve("main.tscn"), String.format(Locale.ROOT, "[gd_scene load_steps=7 format=3]\n\n"
                + "[ext_resource type=\"PackedScene\" path=\"res://land.glb\" id=\"1\"]\n[ext_resource type=\"Script\" path=\"res://fly.gd\" id=\"2\"]\n[ext_resource type=\"Script\" path=\"res://land.gd\" id=\"3\"]\n\n"
                + "[sub_resource type=\"ProceduralSkyMaterial\" id=\"4\"]\nsky_horizon_color = Color(0.79, 0.74, 0.76, 1)\nground_horizon_color = Color(0.79, 0.74, 0.76, 1)\nground_bottom_color = Color(0.62, 0.57, 0.6, 1)\n\n"
                + "[sub_resource type=\"Sky\" id=\"5\"]\nsky_material = SubResource(\"4\")\n\n"
                + "[sub_resource type=\"Environment\" id=\"6\"]\nbackground_mode = 2\nsky = SubResource(\"5\")\nambient_light_source = 3\nambient_light_sky_contribution = 1.0\nambient_light_energy = 0.4\ntonemap_mode = 2\nfog_enabled = true\nfog_light_color = Color(0.79, 0.74, 0.76, 1)\nfog_density = %.7f\nfog_sky_affect = 0.25\n\n"
                + "[node name=\"Main\" type=\"Node3D\"]\n\n[node name=\"Land\" parent=\".\" instance=ExtResource(\"1\")]\nscript = ExtResource(\"3\")\n\n"
                + "[node name=\"Sun\" type=\"DirectionalLight3D\" parent=\".\"]\nrotation_degrees = Vector3(-42, -38, 0)\nlight_color = Color(1, 0.95, 0.88, 1)\nlight_energy = 0.45\nshadow_enabled = true\ndirectional_shadow_max_distance = %.0f\n\n"
                + "[node name=\"Sky\" type=\"WorldEnvironment\" parent=\".\"]\nenvironment = SubResource(\"6\")\n\n"
                + "[node name=\"Camera\" type=\"Camera3D\" parent=\".\"]\nposition = Vector3(0, %.1f, %.1f)\nrotation_degrees = Vector3(-18, 0, 0)\nfar = %.0f\ncurrent = true\nscript = ExtResource(\"2\")\nspeed = %.1f\n",
                0.18 / size, size * 0.6, high, size * 0.38, size * 4, Math.max(5, size * 0.02)));
        text(dir.resolve("CREDITS.txt"), String.join("\n", m.credits) + "\n");
    }

    private static void text(Path p, String s) throws IOException { Files.write(p, s.getBytes(StandardCharsets.UTF_8)); }

    private static void copy(String name, Path dir) throws IOException {
        try (InputStream in = GodotProject.class.getResourceAsStream("/godot/" + name)) { Files.write(dir.resolve(name), Http.readAll(in)); }
    }
}
