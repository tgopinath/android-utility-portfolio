using System.Collections.Generic;
using SiegeLines.Core;
using UnityEngine;
using UnityEngine.Rendering;

namespace SiegeLines.Gameplay
{
    /// <summary>
    /// Decorative props for each world (trees, cacti, snowy pines, crates, lava rocks...), placed
    /// from the level seed so a level always looks the same. Props keep clear of buildings and of
    /// every route between buildings, so they never hide troops. All props merge into one mesh:
    /// one draw call per map.
    /// </summary>
    public static class Scenery
    {
        public const float BuildingClearance = 1.25f;
        public const float RouteClearance = 0.5f;

        public struct Prop { public Vector2 pos; public float yaw, scale; public int kind; }

        static float R(System.Random r, float a, float b) => a + (float)r.NextDouble() * (b - a);

        /// <summary>Where the props go (exposed for tests).</summary>
        public static List<Prop> Place(Match match)
        {
            var level = match.Level;
            var rng = new System.Random(level.seed * 31 + (int)level.theme * 7 + 3);
            var props = new List<Prop>();
            var segments = new List<(Vector2, Vector2)>();
            foreach (var a in match.Buildings)
                foreach (var b in match.Buildings)
                {
                    if (a.Id >= b.Id || !Match.InRange(a, b)) continue;
                    var pts = match.RouteBetween(a.Id, b.Id).Points;
                    for (int i = 0; i < pts.Length - 1; i++) segments.Add((pts[i], pts[i + 1]));
                }

            float hx = GameConfig.MapHalfWidth + 1.3f, hz = GameConfig.MapHalfDepth + 0.8f;
            for (float x = -hx; x <= hx; x += 0.55f)
                for (float z = -hz; z <= hz; z += 0.55f)
                {
                    var p = new Vector2(x + R(rng, -0.25f, 0.25f), z + R(rng, -0.25f, 0.25f));
                    bool edge = Mathf.Abs(p.x) > GameConfig.MapHalfWidth - 0.1f || Mathf.Abs(p.y) > GameConfig.MapHalfDepth - 0.4f;
                    float chance = edge ? 0.55f : 0.07f;
                    if (rng.NextDouble() > chance) continue;
                    if (Mathf.Abs(p.x) > hx - 0.15f || Mathf.Abs(p.y) > hz - 0.15f) continue;
                    if (!Clear(match, segments, p)) continue;
                    props.Add(new Prop { pos = p, yaw = R(rng, 0f, 360f), scale = R(rng, 0.75f, 1.2f) * (edge ? 1.1f : 0.8f), kind = rng.Next(0, 4) });
                }
            return props;
        }

        static bool Clear(Match match, List<(Vector2, Vector2)> segments, Vector2 p)
        {
            foreach (var b in match.Buildings)
                if ((b.Position - p).sqrMagnitude < BuildingClearance * BuildingClearance) return false;
            foreach (var (a, b) in segments)
                if ((Match.ClosestOnSegment(a, b, p) - p).sqrMagnitude < RouteClearance * RouteClearance) return false;
            return true;
        }

        public static GameObject Build(Match match, Transform parent)
        {
            var props = Place(match);
            var mb = new MeshBuilder();
            var theme = match.Level.theme;
            foreach (var pr in props)
            {
                mb.Transform = Matrix4x4.TRS(new Vector3(pr.pos.x, 0f, pr.pos.y), Quaternion.Euler(0f, pr.yaw, 0f), Vector3.one * pr.scale * 0.55f);
                AddProp(mb, theme, pr.kind);
            }
            mb.Transform = Matrix4x4.identity;
            var go = new GameObject("Scenery");
            go.transform.SetParent(parent, false);
            go.AddComponent<MeshFilter>().sharedMesh = mb.ToMesh("Scenery");
            var r = go.AddComponent<MeshRenderer>();
            r.sharedMaterial = Materials.LowPoly;
            r.shadowCastingMode = ShadowCastingMode.On;
            r.receiveShadows = true;
            return go;
        }

        // ───────────────────────────── recipes (unit scale, base at y = 0) ─────────────────────────────

        static Color C(float r, float g, float b) => new Color(r, g, b, 1f);

        static void AddProp(MeshBuilder b, EnvironmentTheme theme, int kind)
        {
            switch (theme)
            {
                case EnvironmentTheme.Desert:
                    if (kind < 2) Cactus(b); else Rock(b, C(0.80f, 0.55f, 0.36f), C(0.70f, 0.45f, 0.30f));
                    break;
                case EnvironmentTheme.Snow:
                    if (kind < 3) Pine(b, C(0.20f, 0.42f, 0.36f), true); else Rock(b, C(0.86f, 0.9f, 0.96f), C(0.68f, 0.74f, 0.84f));
                    break;
                case EnvironmentTheme.Forest:
                    if (kind < 2) Pine(b, C(0.16f, 0.40f, 0.20f), false); else if (kind == 2) RoundTree(b, C(0.24f, 0.55f, 0.24f)); else Bush(b, C(0.22f, 0.48f, 0.22f));
                    break;
                case EnvironmentTheme.Industrial:
                    if (kind < 2) Crates(b); else if (kind == 2) Barrel(b); else Rock(b, C(0.5f, 0.5f, 0.52f), C(0.4f, 0.4f, 0.42f));
                    break;
                case EnvironmentTheme.Volcanic:
                    if (kind < 3) LavaRock(b); else DeadTree(b);
                    break;
                default:
                    if (kind < 2) RoundTree(b, C(0.32f, 0.68f, 0.30f)); else if (kind == 2) Bush(b, C(0.30f, 0.62f, 0.28f)); else Flowers(b);
                    break;
            }
        }

        static void RoundTree(MeshBuilder b, Color leaves)
        {
            b.AddCylinder(Vector3.zero, 0.09f, 0.5f, 5, C(0.48f, 0.32f, 0.2f));
            b.AddCylinder(new Vector3(0, 0.4f, 0), 0.42f, 0.5f, 7, leaves, true, 0.18f);
            b.AddCylinder(new Vector3(0, 0.9f, 0), 0.18f, 0.18f, 7, leaves * new Color(1.08f, 1.08f, 1.08f, 1f), true, 0.02f);
        }

        static void Pine(MeshBuilder b, Color green, bool snowy)
        {
            b.AddCylinder(Vector3.zero, 0.07f, 0.3f, 5, C(0.42f, 0.28f, 0.18f));
            for (int i = 0; i < 3; i++)
            {
                float y = 0.25f + i * 0.32f, r = 0.45f - i * 0.11f;
                b.AddCone(new Vector3(0, y, 0), r, 0.5f, 7, green, i * 20f);
                if (snowy) b.AddCone(new Vector3(0, y + 0.28f, 0), r * 0.45f, 0.22f, 7, C(0.95f, 0.97f, 1f), i * 20f);
            }
        }

        static void Bush(MeshBuilder b, Color c)
        {
            b.AddCylinder(Vector3.zero, 0.3f, 0.22f, 6, c, true, 0.16f);
            b.AddCylinder(new Vector3(0.18f, 0f, 0.1f), 0.2f, 0.18f, 6, c * new Color(1.1f, 1.1f, 1.1f, 1f), true, 0.1f);
        }

        static void Flowers(MeshBuilder b)
        {
            Color[] petals = { C(1f, 0.85f, 0.3f), C(0.95f, 0.45f, 0.55f), C(1f, 1f, 1f) };
            for (int i = 0; i < 4; i++)
            {
                float a = i * 1.7f;
                var p = new Vector3(Mathf.Cos(a) * 0.18f, 0f, Mathf.Sin(a) * 0.18f);
                b.AddBox(p + new Vector3(0, 0.06f, 0), new Vector3(0.02f, 0.12f, 0.02f), C(0.3f, 0.6f, 0.25f));
                b.AddBox(p + new Vector3(0, 0.14f, 0), new Vector3(0.07f, 0.04f, 0.07f), petals[i % 3]);
            }
        }

        static void Rock(MeshBuilder b, Color top, Color side)
        {
            b.AddCylinder(Vector3.zero, 0.3f, 0.2f, 5, side, true, 0.2f);
            b.AddCylinder(new Vector3(0.2f, 0f, -0.12f), 0.16f, 0.13f, 5, top, true, 0.09f);
        }

        static void Cactus(MeshBuilder b)
        {
            var g = C(0.36f, 0.6f, 0.32f);
            b.AddCylinder(Vector3.zero, 0.1f, 0.75f, 6, g, true, 0.08f);
            b.AddBox(new Vector3(0.15f, 0.42f, 0), new Vector3(0.2f, 0.07f, 0.07f), g);
            b.AddBox(new Vector3(0.22f, 0.55f, 0), new Vector3(0.07f, 0.28f, 0.07f), g);
            b.AddBox(new Vector3(-0.13f, 0.3f, 0), new Vector3(0.16f, 0.06f, 0.06f), g);
            b.AddBox(new Vector3(-0.19f, 0.4f, 0), new Vector3(0.06f, 0.2f, 0.06f), g);
        }

        static void Crates(MeshBuilder b)
        {
            var w = C(0.62f, 0.44f, 0.26f);
            b.AddBox(new Vector3(0, 0.15f, 0), new Vector3(0.3f, 0.3f, 0.3f), w);
            b.AddBox(new Vector3(0.32f, 0.12f, 0.05f), new Vector3(0.24f, 0.24f, 0.24f), w * new Color(0.9f, 0.9f, 0.9f, 1f));
            b.AddBox(new Vector3(0.08f, 0.42f, 0.02f), new Vector3(0.22f, 0.22f, 0.22f), w * new Color(1.08f, 1.08f, 1.08f, 1f));
        }

        static void Barrel(MeshBuilder b)
        {
            b.AddCylinder(Vector3.zero, 0.14f, 0.36f, 8, C(0.75f, 0.28f, 0.22f));
            b.AddCylinder(new Vector3(0.3f, 0f, 0.1f), 0.12f, 0.3f, 8, C(0.4f, 0.45f, 0.5f));
        }

        static void LavaRock(MeshBuilder b)
        {
            b.AddCylinder(Vector3.zero, 0.32f, 0.24f, 5, C(0.22f, 0.18f, 0.18f), true, 0.2f);
            b.AddBox(new Vector3(0, 0.245f, 0), new Vector3(0.16f, 0.02f, 0.05f), C(1f, 0.5f, 0.12f));   // glowing crack
            b.AddBox(new Vector3(0.05f, 0.245f, 0.05f), new Vector3(0.05f, 0.02f, 0.14f), C(1f, 0.62f, 0.2f));
        }

        static void DeadTree(MeshBuilder b)
        {
            var w = C(0.25f, 0.2f, 0.18f);
            b.AddCylinder(Vector3.zero, 0.07f, 0.7f, 5, w, true, 0.04f);
            b.AddBox(new Vector3(0.12f, 0.5f, 0), new Vector3(0.24f, 0.04f, 0.04f), w);
            b.AddBox(new Vector3(-0.1f, 0.38f, 0.03f), new Vector3(0.2f, 0.035f, 0.035f), w);
        }
    }

    /// <summary>Theme weather: snow in Frostpeak, embers in Ember Rift, drifting sand in the dunes, leaves in Deepwood.</summary>
    public static class Weather
    {
        public static ParticleSystem Create(EnvironmentTheme theme, Transform parent)
        {
            Color c; float rate, size, speed, gravity, life;
            switch (theme)
            {
                case EnvironmentTheme.Snow: c = new Color(1f, 1f, 1f, 0.9f); rate = 70f; size = 0.07f; speed = 0.2f; gravity = 0.05f; life = 9f; break;
                case EnvironmentTheme.Volcanic: c = new Color(1f, 0.55f, 0.15f, 0.9f); rate = 30f; size = 0.05f; speed = 0.3f; gravity = -0.04f; life = 6f; break;
                case EnvironmentTheme.Desert: c = new Color(0.95f, 0.85f, 0.6f, 0.35f); rate = 25f; size = 0.05f; speed = 0.8f; gravity = 0f; life = 6f; break;
                case EnvironmentTheme.Forest: c = new Color(0.55f, 0.7f, 0.25f, 0.9f); rate = 8f; size = 0.08f; speed = 0.2f; gravity = 0.02f; life = 10f; break;
                default: return null;
            }
            var go = new GameObject("Weather");
            go.transform.SetParent(parent, false);
            // volcanic embers rise from the ground; everything else falls from above
            go.transform.localPosition = new Vector3(0f, theme == EnvironmentTheme.Volcanic ? 0.1f : 5f, 0f);
            var ps = go.AddComponent<ParticleSystem>();
            ps.Stop(true, ParticleSystemStopBehavior.StopEmittingAndClear);
            var main = ps.main;
            main.loop = true;
            main.duration = 5f;
            main.startLifetime = life;
            main.startSpeed = speed;
            main.startSize = new ParticleSystem.MinMaxCurve(size * 0.6f, size * 1.3f);
            main.startColor = c;
            main.gravityModifier = gravity;
            main.maxParticles = 600;
            main.simulationSpace = ParticleSystemSimulationSpace.World;
            main.prewarm = true;
            main.startRotation = new ParticleSystem.MinMaxCurve(0f, Mathf.PI * 2f);
            var em = ps.emission;
            em.rateOverTime = rate * Services.PerformanceGovernor.WeatherScale; // lighter on slow phones
            var shape = ps.shape;
            shape.shapeType = ParticleSystemShapeType.Box;
            shape.scale = new Vector3(GameConfig.MapHalfWidth * 2.6f, 0.1f, GameConfig.MapHalfDepth * 2.4f);
            var vel = ps.velocityOverLifetime;
            vel.enabled = true;
            vel.space = ParticleSystemSimulationSpace.World;
            bool rising = theme == EnvironmentTheme.Volcanic;
            vel.x = new ParticleSystem.MinMaxCurve(theme == EnvironmentTheme.Desert ? 0.6f : -0.1f, theme == EnvironmentTheme.Desert ? 1.0f : 0.1f);
            vel.y = new ParticleSystem.MinMaxCurve(rising ? 0.25f : -0.45f, rising ? 0.6f : -0.25f);
            vel.z = new ParticleSystem.MinMaxCurve(-0.1f, 0.1f);
            var noise = ps.noise;
            noise.enabled = true;
            noise.strength = 0.25f;
            noise.frequency = 0.4f;
            var col = ps.colorOverLifetime;
            col.enabled = true;
            var g = new Gradient();
            g.SetKeys(new[] { new GradientColorKey(Color.white, 0f), new GradientColorKey(Color.white, 1f) },
                      new[] { new GradientAlphaKey(0f, 0f), new GradientAlphaKey(1f, 0.15f), new GradientAlphaKey(1f, 0.8f), new GradientAlphaKey(0f, 1f) });
            col.color = g;
            var r = go.GetComponent<ParticleSystemRenderer>();
            r.sharedMaterial = Materials.UnlitFx;
            r.renderMode = ParticleSystemRenderMode.Billboard;
            r.shadowCastingMode = ShadowCastingMode.Off;
            r.receiveShadows = false;
            ps.Play();
            return ps;
        }
    }
}
