using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;
using UnityEngine.UI;

namespace SiegeLines.UI
{
    /// <summary>
    /// First-battle coaching. Each step shows a speech bubble and an animated finger over the
    /// real map, and only moves on when the player has actually done the thing:
    ///   1. drag from the castle to a building  →  2. capture it  →  3. double-tap to upgrade
    ///   →  4. "take every red building".
    /// </summary>
    public class TutorialOverlay : MonoBehaviour
    {
        public enum Step { Off, Send, Capture, Upgrade, Win }
        public Step Current { get; private set; } = Step.Off;

        GameFlow flow;
        RectTransform root, finger, bubble;
        Image fingerDot, fingerHalo;
        Text bubbleText, stepText;
        CanvasGroup group, bubbleGroup;
        MatchController mc;
        Match match;
        InputController controls;
        int hqId = -1, targetId = -1;
        float t, stepTime;

        public void Init(GameFlow flow, HudScreen hud)
        {
            this.flow = flow;
            root = (RectTransform)transform;
            root.Fill();
            group = Ui.Group(gameObject); // only the Skip button takes taps; the map stays playable underneath

            bubble = Ui.Panel("Bubble", root, new Color(1f, 0.98f, 0.92f, 0.97f), 40).rectTransform;
            bubble.GetComponent<Image>().raycastTarget = false;
            // sits low on the screen, over the player's own side, so the enemy castle stays visible
            bubble.Place(new Vector2(0.5f, 0f), new Vector2(0f, 300f), new Vector2(940f, 250f), new Vector2(0.5f, 0f));
            bubbleGroup = Ui.Group(bubble.gameObject);
            stepText = Ui.Label("Step", bubble, "", Theme.Tiny, new Color(0.35f, 0.42f, 0.6f), TextAnchor.UpperLeft, shadow: false);
            stepText.rectTransform.Fill(44, 0, 44, 22);
            bubbleText = Ui.Label("Text", bubble, "", Theme.Body, Theme.Ink, TextAnchor.MiddleLeft, shadow: false);
            bubbleText.rectTransform.Fill(44, 20, 44, 56);

            var skip = Ui.Button("SkipTutorial", root, "Skip", Theme.Neutral, () => { End(markDone: true); flow.ShowToast("Tutorial skipped. Replay it from Settings."); }, fontSize: Theme.Small);
            ((RectTransform)skip.transform).Place(new Vector2(1f, 1f), new Vector2(-28f, -200f), new Vector2(220f, 110f), new Vector2(1f, 1f));

            finger = Ui.Rect("Finger", root);
            finger.sizeDelta = new Vector2(150f, 150f);
            fingerHalo = Ui.Image("Halo", finger, UiSprites.Glow(), new Color(1f, 1f, 1f, 0.8f));
            fingerHalo.rectTransform.Fill(-40, -40, -40, -40);
            fingerDot = Ui.Image("Dot", finger, UiSprites.Circle(), new Color(1f, 1f, 1f, 0.95f));
            fingerDot.rectTransform.Fill(38, 38, 38, 38);
            var outline = fingerDot.gameObject.AddComponent<Outline>();
            outline.effectColor = new Color(0.1f, 0.15f, 0.3f, 0.6f);
            outline.effectDistance = new Vector2(4f, -4f);

            gameObject.SetActive(false);
        }

        public void Begin(MatchController controller)
        {
            End(markDone: false);
            mc = controller;
            match = mc.Match;
            controls = mc.Controls;
            hqId = -1;
            foreach (var b in match.Buildings) if (b.Owner == Owners.Player && b.Type == BuildingType.Headquarters) hqId = b.Id;
            if (hqId < 0) foreach (var b in match.Buildings) if (b.Owner == Owners.Player) { hqId = b.Id; break; }
            targetId = NearestNeutral(hqId);
            controls.Sent += OnSent;
            controls.UpgradedBuilding += OnUpgraded;
            match.Captured += OnCaptured;
            gameObject.SetActive(true);
            transform.SetAsLastSibling();
            Go(Step.Send);
        }

        public void End(bool markDone)
        {
            if (controls != null) { controls.Sent -= OnSent; controls.UpgradedBuilding -= OnUpgraded; }
            if (match != null) match.Captured -= OnCaptured;
            controls = null; match = null;
            Current = Step.Off;
            if (markDone) Settings.TutorialDone = true;
            gameObject.SetActive(false);
        }

        int NearestNeutral(int from)
        {
            if (from < 0) return -1;
            var a = match.Get(from);
            int best = -1; float d = float.MaxValue;
            foreach (var b in match.Buildings)
            {
                if (b.Owner != Owners.Neutral || !Match.InRange(a, b)) continue;
                float x = (b.Position - a.Position).sqrMagnitude + b.Troops * 0.4f; // close and weak
                if (x < d) { d = x; best = b.Id; }
            }
            return best;
        }

        void Go(Step s)
        {
            Current = s;
            stepTime = 0f;
            switch (s)
            {
                case Step.Send:
                    Say(1, "Drag from your <b>castle</b> to the building it points at to send troops.");
                    break;
                case Step.Capture:
                    Say(2, "Each troop beats one defender. Send more than the number shown to <b>capture</b> it!");
                    break;
                case Step.Upgrade:
                    Say(3, "Nice! <b>Double-tap</b> your castle to upgrade it: it makes troops faster. (Costs 10 troops.)");
                    break;
                case Step.Win:
                    Say(4, "Take every <color=#E04848><b>red</b></color> building to win. Good luck, commander!");
                    break;
            }
        }

        void Say(int n, string text)
        {
            stepText.text = $"TRAINING  {n}/4";
            bubbleText.text = text;
        }

        void OnSent(System.Collections.Generic.IReadOnlyList<int> from, int to, int n) { if (Current == Step.Send) Go(Step.Capture); }

        void OnCaptured(Building b, int old)
        {
            if (b.Owner != Owners.Player) return;
            if (Current == Step.Send || Current == Step.Capture) Go(Step.Upgrade);
        }

        void OnUpgraded(int id) { if (Current == Step.Upgrade) Go(Step.Win); }

        Vector2 CanvasPoint(Vector2 ground, float height = 0.6f)
        {
            var cam = GameRoot.Instance.MainCamera;
            Vector3 sp = cam.WorldToScreenPoint(new Vector3(ground.x, height, ground.y));
            RectTransformUtility.ScreenPointToLocalPointInRectangle(root, sp, flow.UiCamera, out var local);
            return local;
        }

        void Update()
        {
            if (Current == Step.Off || match == null) return;
            t += Time.unscaledDeltaTime;
            stepTime += Time.unscaledDeltaTime;
            bubbleGroup.alpha = Mathf.Clamp01(stepTime / 0.25f);

            // keep the target sensible if the AI grabbed it first
            if (Current == Step.Send || Current == Step.Capture)
            {
                var tb = targetId >= 0 ? match.Get(targetId) : null;
                if (tb == null || tb.Owner != Owners.Neutral) targetId = NearestNeutral(hqId);
            }
            if (Current == Step.Win && stepTime > 5f) { End(markDone: false); return; }

            bool showFinger = hqId >= 0 && (Current == Step.Send || Current == Step.Upgrade || (Current == Step.Capture && stepTime > 3f && match.IncomingTroops(Mathf.Max(0, targetId), Owners.Player) == 0));
            finger.gameObject.SetActive(showFinger);
            if (!showFinger) return;

            var hq = match.Get(hqId);
            if (Current == Step.Upgrade)
            {
                // two quick taps on the castle, then a rest
                float c = Mathf.Repeat(t, 1.4f);
                bool down = (c > 0.1f && c < 0.22f) || (c > 0.36f && c < 0.48f);
                finger.anchoredPosition = CanvasPoint(hq.Position);
                float s = down ? 0.82f : 1f;
                finger.localScale = new Vector3(s, s, 1f);
                fingerHalo.color = new Color(1f, 1f, 1f, down ? 1f : 0.55f);
                return;
            }

            if (targetId < 0) { finger.gameObject.SetActive(false); return; }
            var target = match.Get(targetId);
            // press on the castle, drag along the route, release on the target
            float cyc = Mathf.Repeat(t, 2.2f);
            float k;
            if (cyc < 0.35f) k = 0f;
            else if (cyc < 1.55f) k = Mathf.SmoothStep(0f, 1f, (cyc - 0.35f) / 1.2f);
            else k = 1f;
            var route = match.RouteBetween(hqId, targetId);
            Vector2 g = route.PointAt(k * route.Length);
            finger.anchoredPosition = CanvasPoint(g, 0.3f);
            bool pressed = cyc > 0.2f && cyc < 1.7f;
            float sc = pressed ? 0.85f : 1f;
            finger.localScale = new Vector3(sc, sc, 1f);
            fingerHalo.color = new Color(1f, 1f, 1f, cyc > 1.9f ? 0f : (pressed ? 0.95f : 0.5f));
        }
    }
}
