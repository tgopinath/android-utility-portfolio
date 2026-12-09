using System.Collections;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;
using UnityEngine.TestTools;

namespace SiegeLines.Tests
{
    public class PhysicsPlayTests
    {
        MatchController mc;

        [UnitySetUp]
        public IEnumerator Boot()
        {
            for (int i = 0; i < 120 && (GameRoot.Instance == null || GameRoot.Instance.GetComponent<MatchController>()?.Match == null); i++)
                yield return null;
            mc = GameRoot.Instance.GetComponent<MatchController>();
            Settings.ResetAll();
            SiegeLines.UI.GameFlow.Instance.Play(LevelData.Demo(Difficulty.Easy), tutorial: false);
            yield return null;
            yield return null;
        }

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
        public IEnumerator Capture_FiresShockwaveDebrisAndShake_ThenCameraSettlesAtRest()
        {
            var cam = GameRoot.Instance.MainCamera.transform;
            Vector3 restPos = cam.position;
            Quaternion restRot = cam.rotation;

            var hq = PlayerHq();
            hq.Troops = 60f;
            var target = NearestNeutral(hq);
            bool sawWave = false, sawDebris = false, sawShake = false, moved = false;
            Assert.AreEqual(SendResult.Ok, mc.Match.Send(Owners.Player, hq.Id, target.Id, 1f));

            float until = Time.time + 6f;
            while (Time.time < until)
            {
                yield return null;
                sawWave |= mc.Effects.ActiveShockwaves > 0;
                sawDebris |= mc.Effects.ActiveDebris > 0;
                sawShake |= mc.Shake.Trauma > 0f;
                moved |= (cam.position - restPos).sqrMagnitude > 1e-8f;
                if (target.Owner == Owners.Player && sawWave) break;
            }
            Assert.AreEqual(Owners.Player, target.Owner);
            Assert.IsTrue(sawWave, "capture shockwave");
            Assert.IsTrue(sawDebris, "fallen defenders burst into debris");
            Assert.IsTrue(sawShake && moved, "camera shakes");

            until = Time.time + 3f;
            while (Time.time < until && (mc.Shake.Trauma > 0f || mc.Effects.ActiveDebris > 0)) yield return null;
            yield return null;
            Assert.AreEqual(0, mc.Effects.ActiveDebris, "debris fades out");
            Assert.Less((cam.position - restPos).magnitude, 1e-5f, "camera returns exactly to rest");
            Assert.Less(Quaternion.Angle(cam.rotation, restRot), 1e-3f);
        }

        [UnityTest]
        public IEnumerator Pressing_ShowsTheSendRange_AndReleaseHidesIt()
        {
            var hq = PlayerHq();
            var c = mc.Controls;
            c.PointerDown(hq.Position, Time.unscaledTime);
            yield return null;
            Assert.AreEqual(1, c.VisibleRangeRings);
            c.PointerUp(hq.Position, Time.unscaledTime);
            yield return null;
            Assert.AreEqual(0, c.VisibleRangeRings);
        }

        [UnityTest]
        public IEnumerator AimedPreview_FollowsTheRealRoute()
        {
            var d = new LevelData { name = "bend" };
            d.buildings.Add(new BuildingSpec(BuildingType.Headquarters, 0f, -4f, Owners.Player, 20));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 3f, Owners.Neutral, 5));
            d.buildings.Add(new BuildingSpec(BuildingType.Tower, 0f, -0.5f, Owners.Neutral, 5)); // right in the way
            d.buildings.Add(new BuildingSpec(BuildingType.Headquarters, 2f, 7f, 2, 20));
            SiegeLines.UI.GameFlow.Instance.Play(d, tutorial: false);
            yield return null;
            int routePoints = mc.Match.RouteBetween(0, 1).Points.Length;
            Assert.Greater(routePoints, 2);
            var c = mc.Controls;
            c.PointerDown(new Vector2(0f, -4f), Time.unscaledTime);
            c.PointerMove(new Vector2(0f, 3f));
            yield return null;
            Assert.AreEqual(1, c.Target);
            var line = c.GetComponentInChildren<LineRenderer>();
            Assert.IsNotNull(line);
            Assert.AreEqual(routePoints, line.positionCount, "the preview bends exactly like the troops will walk");
            c.Cancel();
        }

        [UnityTest]
        public IEnumerator Clash_OnTheBattlefieldBurstsDebris()
        {
            // a player base and an enemy base attack each other along the same corridor
            var m = mc.Match;
            var hq = PlayerHq();
            var mid = NearestNeutral(hq);
            mid.Owner = Owners.Player; mid.Troops = 30f;
            Building enemyMid = null; float d = float.MaxValue;
            foreach (var b in m.Buildings)
                if (b.Owner == Owners.Neutral && Match.InRange(b, mid)) { float x = (b.Position - mid.Position).sqrMagnitude; if (x < d) { d = x; enemyMid = b; } }
            enemyMid.Owner = 2; enemyMid.Troops = 30f;
            int clashes = 0;
            m.Clashed += (p, a, b, k) => clashes++;
            m.Send(Owners.Player, mid.Id, enemyMid.Id, 1f);
            m.Send(2, enemyMid.Id, mid.Id, 1f);
            float until = Time.time + 5f;
            bool sawDebris = false;
            while (Time.time < until && clashes == 0) yield return null;
            for (int i = 0; i < 3; i++) { yield return null; sawDebris |= mc.Effects.ActiveDebris > 0; }
            Assert.Greater(clashes, 0);
            Assert.IsTrue(sawDebris);
        }

        [UnityTest]
        public IEnumerator Render_FrameMidBattleForReview()
        {
            var d = new LevelData { name = "render" };
            d.buildings.Add(new BuildingSpec(BuildingType.Headquarters, -1.5f, -5.5f, Owners.Player, 60));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 2.0f, -2.6f, Owners.Player, 40));
            d.buildings.Add(new BuildingSpec(BuildingType.Tower, 0f, 0f, Owners.Neutral, 12));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, -2.0f, 2.6f, 2, 40));
            d.buildings.Add(new BuildingSpec(BuildingType.Headquarters, 1.5f, 5.5f, 2, 60));
            d.buildings.Add(new BuildingSpec(BuildingType.Factory, -3.2f, -0.8f, Owners.Neutral, 8));
            d.buildings.Add(new BuildingSpec(BuildingType.Factory, 3.2f, 0.8f, Owners.Neutral, 8));
            SiegeLines.UI.GameFlow.Instance.Play(d, tutorial: false);
            yield return null;
            var m = mc.Match;
            Assert.AreEqual(SendResult.Ok, m.Send(Owners.Player, 1, 3, 1f)); // the two barracks charge each other around the tower
            Assert.AreEqual(SendResult.Ok, m.Send(2, 3, 1, 1f));
            int clashes = 0;
            m.Clashed += (p, a, b, k) => clashes++;
            m.Send(Owners.Player, 0, 5, 0.5f); // and the HQ takes a factory
            float until = Time.time + 8f;
            while (Time.time < until && clashes < 3) yield return null;
            for (int i = 0; i < 6; i++) yield return null;
            Assert.Greater(clashes, 0, "the columns met");
            var c = mc.Controls;
            c.PointerDown(m.Get(0).Position, Time.unscaledTime);
            c.PointerMove(m.Get(2).Position);
            yield return null;
            string path = null;
            Time.timeScale = 0.15f; // slow motion so the frame catches debris in the air
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1080, "phase3-physics.png", x => path = x);
            Time.timeScale = 1f;
            c.Cancel();
            Assert.Greater(new System.IO.FileInfo(path).Length, 10_000);
        }
    }
}
