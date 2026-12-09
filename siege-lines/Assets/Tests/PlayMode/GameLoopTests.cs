using System.Collections;
using System.IO;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;
using UnityEngine.TestTools;

namespace SiegeLines.Tests
{
    /// <summary>
    /// Boots the real game (GameRoot starts itself after the scene loads) and drives it the way
    /// a finger would. Unexpected Debug.LogError/exception output fails these tests.
    /// </summary>
    public class GameLoopTests
    {
        MatchController mc;

        [UnitySetUp]
        public IEnumerator Boot()
        {
            for (int i = 0; i < 120 && (GameRoot.Instance == null || GameRoot.Instance.GetComponent<MatchController>()?.Match == null); i++)
                yield return null;
            Assert.IsNotNull(GameRoot.Instance, "GameRoot boots itself");
            mc = GameRoot.Instance.GetComponent<MatchController>();
            Assert.IsNotNull(mc, "GameRoot starts the match controller");
            Settings.ResetAll();                                // same preferences for every test
            SiegeLines.UI.GameFlow.Instance.Play(LevelData.Demo(Difficulty.Easy), tutorial: false); // same starting point for every test
            yield return null;
            yield return null;
        }

        static Vector3 World(Building b, float y = 0f) => new Vector3(b.Position.x, y, b.Position.y);

        Building PlayerHq()
        {
            foreach (var b in mc.Match.Buildings) if (b.Owner == Owners.Player && b.Type == BuildingType.Headquarters) return b;
            return null;
        }

        Building NearestNeutral(Building from)
        {
            Building best = null; float d = float.MaxValue;
            foreach (var b in mc.Match.Buildings)
            {
                if (b.Owner != Owners.Neutral) continue;
                float x = (b.Position - from.Position).sqrMagnitude;
                if (x < d) { d = x; best = b; }
            }
            return best;
        }

        [UnityTest]
        public IEnumerator Match_BuildsAViewForEveryBuilding_AndLabelsShowTroops()
        {
            Assert.AreEqual(mc.Match.Buildings.Count, mc.View.Views.Count);
            yield return null;
            foreach (var b in mc.Match.Buildings)
                Assert.AreEqual(b.TroopCount.ToString(), mc.View.ViewOf(b.Id).Label.text, $"label of building {b.Id}");
        }

        [UnityTest]
        public IEnumerator Camera_ShowsEveryBuildingOnScreen()
        {
            yield return null;
            var cam = GameRoot.Instance.MainCamera;
            foreach (var b in mc.Match.Buildings)
            {
                Vector3 v = cam.WorldToViewportPoint(World(b, 0.5f));
                Assert.That(v.z > 0 && v.x > 0.02f && v.x < 0.98f && v.y > 0.05f && v.y < 0.95f, $"building {b.Id} is off screen at {v}");
            }
        }

        [UnityTest]
        public IEnumerator ScreenToGround_HitsTheBuildingUnderTheFinger()
        {
            yield return null;
            var cam = GameRoot.Instance.MainCamera;
            foreach (var b in mc.Match.Buildings)
            {
                Vector3 screen = cam.WorldToScreenPoint(World(b));
                Vector2 g = mc.Controls.ScreenToGround(screen);
                Assert.Less((g - b.Position).magnitude, 0.01f);
                Assert.AreEqual(b.Id, mc.View.BuildingAt(g));
            }
        }

        [UnityTest]
        public IEnumerator Drag_SendsTroopsThatMarchAndAreDrawn()
        {
            var hq = PlayerHq();
            var target = NearestNeutral(hq);
            int before = hq.TroopCount;
            int sentTotal = 0;
            mc.Controls.Sent += (s, t, n) => sentTotal = n;

            var c = mc.Controls;
            c.PointerDown(hq.Position, Time.unscaledTime);
            c.PointerMove(Vector2.Lerp(hq.Position, target.Position, 0.5f));
            c.PointerMove(target.Position);
            Assert.AreEqual(target.Id, c.Target, "finger over the target aims at it");
            c.PointerUp(target.Position, Time.unscaledTime);

            Assert.AreEqual(before / 2, sentTotal, "half the garrison is sent");
            for (int i = 0; i < 20; i++) yield return null;
            Assert.Greater(mc.Match.Squads.Count, 0);
            Assert.Greater(mc.View.SoldiersDrawnLastFrame, 0, "marching soldiers are drawn");
        }

        [UnityTest]
        public IEnumerator Sweep_AddsSeveralBuildingsToOneAttack()
        {
            var hq = PlayerHq();
            var second = NearestNeutral(hq);
            second.Owner = Owners.Player; second.Troops = 10f; // pretend we already own a second base
            Building target = null; float d = float.MaxValue;
            foreach (var b in mc.Match.Buildings)
                if (b.Owner == Owners.Neutral && Match.InRange(hq, b) && Match.InRange(second, b))
                {
                    float x = (b.Position - second.Position).sqrMagnitude;
                    if (x < d) { d = x; target = b; }
                }
            Assert.IsNotNull(target);

            var c = mc.Controls;
            c.PointerDown(hq.Position, Time.unscaledTime);
            c.PointerMove(Vector2.Lerp(hq.Position, second.Position, 0.5f));
            c.PointerMove(second.Position);
            c.PointerMove(target.Position);
            Assert.AreEqual(2, c.Sources.Count);
            c.PointerUp(target.Position, Time.unscaledTime);
            yield return null;
            Assert.Greater(mc.Match.IncomingTroops(target.Id, Owners.Player), 0);
            Assert.Less(second.TroopCount, 10, "the swept building sent troops too");
        }

        [UnityTest]
        public IEnumerator DoubleTap_UpgradesTheBuilding_AndSwapsItsMesh()
        {
            var hq = PlayerHq();
            hq.Troops = 30f;
            var meshBefore = mc.View.ViewOf(hq.Id).BodyFilter.sharedMesh;
            var c = mc.Controls;
            float t = Time.unscaledTime;
            c.PointerDown(hq.Position, t); c.PointerUp(hq.Position, t + 0.05f);
            c.PointerDown(hq.Position, t + 0.15f); c.PointerUp(hq.Position, t + 0.2f);
            Assert.AreEqual(2, hq.Level);
            yield return null;
            Assert.AreNotSame(meshBefore, mc.View.ViewOf(hq.Id).BodyFilter.sharedMesh);
        }

        [UnityTest]
        public IEnumerator SlowTaps_DoNotUpgrade()
        {
            var hq = PlayerHq();
            hq.Troops = 30f;
            var c = mc.Controls;
            c.PointerDown(hq.Position, 1f); c.PointerUp(hq.Position, 1.05f);
            c.PointerDown(hq.Position, 2f); c.PointerUp(hq.Position, 2.05f);
            yield return null;
            Assert.AreEqual(1, hq.Level);
        }

        [UnityTest]
        public IEnumerator Ai_PlaysOnItsOwn()
        {
            Time.timeScale = 8f;
            try
            {
                float until = Time.time + 20f;
                while (Time.time < until && mc.Match.BuildingCount(2) < 2) yield return null;
            }
            finally { Time.timeScale = 1f; }
            Assert.GreaterOrEqual(mc.Match.BuildingCount(2), 2, "the enemy expands within 20 game-seconds");
        }

        [UnityTest]
        public IEnumerator Render_CapturesAFrameForReview()
        {
            // play a few seconds so there is something on the map, then render the camera off-screen
            Time.timeScale = 6f;
            try
            {
                var hq = PlayerHq();
                var c = mc.Controls;
                var target = NearestNeutral(hq);
                c.PointerDown(hq.Position, 0f); c.PointerMove(target.Position); c.PointerUp(target.Position, 0f);
                float until = Time.time + 6f;
                while (Time.time < until) yield return null;
                c.PointerDown(hq.Position, 0f); c.PointerMove(target.Position);
                yield return null; // Camera.Render below draws the frame itself (WaitForEndOfFrame never fires in batch mode)
                string path = null;
                yield return CaptureFrame(GameRoot.Instance.MainCamera, 540, 1080, "phase2-gameplay.png", p => path = p);
                c.Cancel();
                Assert.IsTrue(File.Exists(path));
                Assert.Greater(new FileInfo(path).Length, 10_000, "a real image, not a blank frame");
            }
            finally { Time.timeScale = 1f; }
        }

        /// <summary>
        /// Captures a real frame: the camera renders into a texture during the normal frame, so
        /// GPU-instanced draws queued in LateUpdate (soldiers, debris) are included.
        /// </summary>
        internal static IEnumerator CaptureFrame(Camera cam, int w, int h, string file, System.Action<string> done)
        {
            var rt = new RenderTexture(w, h, 24);
            var prev = cam.targetTexture;
            cam.targetTexture = rt;
            // the UI has its own camera; render it into the same texture so screens are in the shot
            var ui = SiegeLines.UI.GameFlow.Instance != null ? SiegeLines.UI.GameFlow.Instance.UiCamera : null;
            if (ui != null) ui.targetTexture = rt;
            yield return null;
            yield return null;
            RenderTexture.active = rt;
            var tex = new Texture2D(w, h, TextureFormat.RGB24, false);
            tex.ReadPixels(new Rect(0, 0, w, h), 0, 0);
            tex.Apply();
            RenderTexture.active = null;
            cam.targetTexture = prev;
            if (ui != null) ui.targetTexture = null;
            string dir = Path.Combine(Application.dataPath, "..", "Logs");
            Directory.CreateDirectory(dir);
            string path = Path.GetFullPath(Path.Combine(dir, file));
            File.WriteAllBytes(path, tex.EncodeToPNG());
            Object.Destroy(tex);
            rt.Release();
            Object.Destroy(rt);
            done?.Invoke(path);
        }

        internal static string Capture(Camera cam, int w, int h, string file)
        {
            var rt = new RenderTexture(w, h, 24);
            var prev = cam.targetTexture;
            cam.targetTexture = rt;
            cam.Render();
            RenderTexture.active = rt;
            var tex = new Texture2D(w, h, TextureFormat.RGB24, false);
            tex.ReadPixels(new Rect(0, 0, w, h), 0, 0);
            tex.Apply();
            cam.targetTexture = prev;
            RenderTexture.active = null;
            string dir = Path.Combine(Application.dataPath, "..", "Logs");
            Directory.CreateDirectory(dir);
            string path = Path.GetFullPath(Path.Combine(dir, file));
            File.WriteAllBytes(path, tex.EncodeToPNG());
            Object.Destroy(tex);
            rt.Release();
            Object.Destroy(rt);
            return path;
        }
    }
}
