using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using SiegeLines.Services;
using UnityEngine;

namespace SiegeLines.Tests
{
    public class AudioFxTests
    {
        static float Peak(float[] x) { float m = 0f; foreach (var v in x) m = Mathf.Max(m, Mathf.Abs(v)); return m; }
        static float Rms(float[] x) { double s = 0; foreach (var v in x) s += v * v; return (float)System.Math.Sqrt(s / Mathf.Max(1, x.Length)); }

        [Test]
        public void EverySoundEffect_RendersCleanly()
        {
            foreach (Sfx s in System.Enum.GetValues(typeof(Sfx)))
            {
                var x = SoundBank.Render(s);
                Assert.Greater(x.Length, Synth.Rate / 50, $"{s} too short");
                Assert.Less(x.Length, Synth.Rate * 3, $"{s} too long for an effect");
                Assert.LessOrEqual(Peak(x), 1f, $"{s} clips");
                Assert.Greater(Rms(x), 0.01f, $"{s} is silent");
                foreach (var v in x) Assert.IsFalse(float.IsNaN(v), $"{s} has NaN");
                Assert.Less(Mathf.Abs(x[x.Length - 1]), 0.05f, $"{s} ends with a click");
            }
        }

        [Test]
        public void SoundEffects_AreDistinct()
        {
            var a = SoundBank.Render(Sfx.Capture);
            var b = SoundBank.Render(Sfx.CaptureLost);
            Assert.AreNotEqual(a.Length, b.Length, "winning and losing a building sound different");
        }

        [Test]
        public void MusicLoops_RenderAtTempo_WithoutClipping()
        {
            foreach (MusicBank.Track t in System.Enum.GetValues(typeof(MusicBank.Track)))
            {
                var x = MusicBank.Render(t);
                float bpm = t == MusicBank.Track.Battle ? 112f : 84f;
                float expected = 8 * 4 * 60f / bpm;
                Assert.AreEqual(expected, x.Length / (float)Synth.Rate, 0.01f, $"{t} loop length");
                Assert.LessOrEqual(Peak(x), 1f);
                Assert.Greater(Rms(x), 0.03f, $"{t} is too quiet");
                // seamless loop: the end and the start are both near silence-to-attack, no big jump
                Assert.Less(Mathf.Abs(x[x.Length - 1] - x[0]), 0.25f, $"{t} jumps at the loop point");
            }
        }

        [Test]
        public void Scenery_KeepsClearOfBuildingsAndRoutes()
        {
            int total = 0;
            foreach (int n in new[] { 1, 12, 20, 40, 60, 75, 90, 100 })
            {
                var m = new Match(Campaign.Level(n));
                var props = Scenery.Place(m);
                total += props.Count;
                foreach (var p in props)
                {
                    foreach (var b in m.Buildings)
                        Assert.GreaterOrEqual((b.Position - p.pos).magnitude, Scenery.BuildingClearance - 1e-3f, $"level {n}: prop on a building");
                    foreach (var a in m.Buildings)
                        foreach (var b in m.Buildings)
                        {
                            if (a.Id >= b.Id || !Match.InRange(a, b)) continue;
                            var pts = m.RouteBetween(a.Id, b.Id).Points;
                            for (int i = 0; i < pts.Length - 1; i++)
                                Assert.GreaterOrEqual((Match.ClosestOnSegment(pts[i], pts[i + 1], p.pos) - p.pos).magnitude,
                                    Scenery.RouteClearance - 1e-3f, $"level {n}: prop on a route");
                        }
                }
                Assert.Greater(props.Count, 10, $"level {n} has some scenery");
            }
            Assert.Greater(total, 150);
        }

        [Test]
        public void Scenery_IsTheSameEveryTime()
        {
            var a = Scenery.Place(new Match(Campaign.Level(33)));
            var b = Scenery.Place(new Match(Campaign.Level(33)));
            Assert.AreEqual(a.Count, b.Count);
            for (int i = 0; i < a.Count; i++) Assert.AreEqual(a[i].pos, b[i].pos);
        }

        [Test]
        public void Scenery_IsOneMesh()
        {
            var go = new GameObject("t");
            try
            {
                var s = Scenery.Build(new Match(Campaign.Level(52)), go.transform);
                Assert.AreEqual(1, go.GetComponentsInChildren<MeshRenderer>().Length, "one draw call for all props");
                Assert.Greater(s.GetComponent<MeshFilter>().sharedMesh.vertexCount, 500);
            }
            finally { Object.DestroyImmediate(go); }
        }
    }
}
