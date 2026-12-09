using System;
using System.Collections.Generic;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;
using UnityEngine.UI;

namespace SiegeLines.UI
{
    /// <summary>
    /// In-match HUD: pause, a strength bar (share of all troops per side), the clock, the
    /// send-amount picker, hints when a send fails, and the first-match tutorial.
    /// </summary>
    public class HudScreen : UiScreen
    {
        public TutorialOverlay Tutorial { get; private set; }
        readonly Image[] segments = new Image[Owners.Max];
        Text timeText, strengthText;
        Action<int> sendHighlight;
        InputController boundControls;
        int[] troops = new int[Owners.Max];
        int shownSeconds = -1, shownMine = -1, shownEnemy = -1;
        CanvasGroup introGroup;
        Text introTitle, introSub;
        readonly Text[] introGoals = new Text[3];
        float introTime = -1f;
        public const float IntroSeconds = 3f;
        public bool IntroVisible => introGroup != null && introGroup.alpha > 0.01f;

        protected override void Build()
        {
            var top = Ui.Image("TopShade", Root, UiSprites.Gradient(0f, 0.55f), Theme.Ink);
            top.rectTransform.anchorMin = new Vector2(0f, 1f); top.rectTransform.anchorMax = Vector2.one;
            top.rectTransform.pivot = new Vector2(0.5f, 1f);
            top.rectTransform.sizeDelta = new Vector2(0f, 340f);

            var pause = Ui.IconButton("Pause", Safe, UiSprites.Pause(), Theme.Neutral, () => Flow.PauseGame());
            ((RectTransform)pause.transform).Place(new Vector2(0f, 1f), new Vector2(28f, -28f), new Vector2(150f, 150f), new Vector2(0f, 1f));

            // strength bar
            var barBg = Ui.Panel("Strength", Safe, new Color(0f, 0f, 0f, 0.45f), 24);
            barBg.raycastTarget = false;
            barBg.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -52f), new Vector2(560f, 56f), new Vector2(0.5f, 1f));
            var inner = Ui.Rect("Segments", barBg.transform).Fill(6, 6, 6, 6);
            inner.gameObject.AddComponent<RectMask2D>();
            for (int o = 0; o < Owners.Max; o++)
            {
                var seg = Ui.Image("Owner" + o, inner, UiSprites.Rounded(14), Owners.ColorOf(o));
                seg.rectTransform.anchorMin = new Vector2(0f, 0f); seg.rectTransform.anchorMax = new Vector2(0f, 1f);
                seg.rectTransform.offsetMin = seg.rectTransform.offsetMax = Vector2.zero;
                segments[o] = seg;
            }
            var pill = Ui.Panel("StrengthPill", Safe, new Color(0f, 0f, 0f, 0.4f), 26);
            pill.raycastTarget = false;
            pill.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -116f), new Vector2(520f, 62f), new Vector2(0.5f, 1f));
            strengthText = Ui.Label("StrengthText", pill.transform, "", Theme.Tiny, Theme.Text);
            strengthText.rectTransform.Fill();

            // clock
            var clockBg = Ui.Panel("Clock", Safe, new Color(0f, 0f, 0f, 0.45f), 30);
            clockBg.raycastTarget = false;
            clockBg.rectTransform.Place(new Vector2(1f, 1f), new Vector2(-28f, -40f), new Vector2(230f, 96f), new Vector2(1f, 1f));
            var ic = Ui.Image("Icon", clockBg.transform, UiSprites.Clock(), Theme.TextDim);
            ic.rectTransform.Place(new Vector2(0f, 0.5f), new Vector2(18f, 0f), new Vector2(56f, 56f), new Vector2(0f, 0.5f));
            timeText = Ui.Label("Time", clockBg.transform, "0:00", Theme.Body);
            timeText.rectTransform.Fill(74, 0, 12, 0);

            // send amount
            var send = Ui.Rect("SendBar", Safe);
            send.Place(new Vector2(0.5f, 0f), new Vector2(0f, 40f), new Vector2(980f, 200f), new Vector2(0.5f, 0f));
            var sendLabel = Ui.Label("SendLabel", send, "TROOPS PER SEND", Theme.Tiny, Theme.TextDim);
            sendLabel.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, 0f), new Vector2(980f, 50f), new Vector2(0.5f, 1f));
            var fr = GameConfig.SendFractions;
            var labels = new string[fr.Length];
            for (int i = 0; i < fr.Length; i++) labels[i] = Mathf.RoundToInt(fr[i] * 100) + "%";
            sendHighlight = Chips("Send", send, labels, Settings.SendIndex, i =>
            {
                Settings.SendIndex = i;
                if (Flow.Matches.Controls != null) Flow.Matches.Controls.SendFraction = Settings.SendFraction;
            }, new Vector2(0f, -58f), 860f, 130f, Theme.Body);

            // level intro card
            var intro = Ui.Panel("Intro", Safe, new Color(0.06f, 0.08f, 0.16f, 0.9f), 40);
            intro.raycastTarget = false;
            intro.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, 120f), new Vector2(900f, 420f));
            introGroup = Ui.Group(intro.gameObject);
            introGroup.blocksRaycasts = false;
            introTitle = Ui.Label("IntroTitle", intro.transform, "", Theme.H2);
            introTitle.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -36f), new Vector2(860f, 90f), new Vector2(0.5f, 1f));
            introSub = Ui.Label("IntroSub", intro.transform, "", Theme.Small, Theme.TextDim, bold: false);
            introSub.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -126f), new Vector2(860f, 56f), new Vector2(0.5f, 1f));
            for (int i = 0; i < 3; i++)
            {
                var star = Ui.Image("GoalStar" + i, intro.transform, UiSprites.Star(), Theme.Gold);
                star.rectTransform.Place(new Vector2(0f, 1f), new Vector2(110f, -200f - i * 64f), new Vector2(48f, 48f), new Vector2(0f, 1f));
                introGoals[i] = Ui.Label("Goal" + i, intro.transform, "", Theme.Small, Theme.Text, TextAnchor.MiddleLeft, bold: false);
                introGoals[i].rectTransform.Place(new Vector2(0f, 1f), new Vector2(176f, -196f - i * 64f), new Vector2(680f, 56f), new Vector2(0f, 1f));
            }
            introGroup.alpha = 0f;

            Tutorial = Ui.Rect("Tutorial", Root).gameObject.AddComponent<TutorialOverlay>();
            Tutorial.Init(Flow, this);
        }

        public void RefreshSend() => sendHighlight(Settings.SendIndex);

        /// <summary>Hooks the HUD to the match that just started (controls are rebuilt per match).</summary>
        public void BindMatch(bool tutorial)
        {
            shownSeconds = shownMine = shownEnemy = -1;
            if (boundControls != null) boundControls.Rejected -= OnRejected;
            boundControls = Flow.Matches.Controls;
            if (boundControls != null) boundControls.Rejected += OnRejected;
            RefreshSend();
            if (tutorial) Tutorial.Begin(Flow.Matches); else Tutorial.End(markDone: false);

            var level = Flow.CurrentLevel;
            introTime = -1f;
            introGroup.alpha = 0f;
            if (!tutorial && level != null && (level.IsCampaign || level.IsDaily))
            {
                introTitle.text = level.name;
                introSub.text = level.subtitle;
                var goals = Campaign.StarGoals(level);
                for (int i = 0; i < 3; i++) introGoals[i].text = goals[i];
                introTime = 0f;
            }
        }

        public void OnMatchOver() => Tutorial.End(markDone: false);

        void OnRejected(SendResult r)
        {
            switch (r)
            {
                case SendResult.OutOfRange: Flow.ShowToast("Too far! Send from a closer building"); break;
                case SendResult.NoTroops: Flow.ShowToast("No troops left to send"); break;
            }
        }

        protected override void Update()
        {
            base.Update();
            var m = Flow != null && Flow.Matches != null ? Flow.Matches.Match : null;
            if (!IsShown || m == null || m.Level.demo) return;

            if (introTime >= 0f)
            {
                introTime += Time.unscaledDeltaTime;
                float a = Mathf.Clamp01(introTime / 0.25f) * Mathf.Clamp01((IntroSeconds - introTime) / 0.4f);
                introGroup.alpha = a;
                if (introTime >= IntroSeconds) introTime = -1f;
            }

            int t = Mathf.FloorToInt(m.Elapsed);
            if (t != shownSeconds) { shownSeconds = t; timeText.text = $"{t / 60}:{t % 60:00}"; } // strings only when they change

            int total = 0;
            for (int o = 0; o < Owners.Max; o++) { troops[o] = o == Owners.Neutral ? 0 : m.TotalTroops(o); total += troops[o]; }
            float x = 0f;
            // the player's share from the left, rivals after it
            int[] order = { Owners.Player, 2, 3, 4, 0 };
            foreach (int o in order)
            {
                float w = total > 0 ? troops[o] / (float)total : (o == Owners.Player ? 0.5f : 0f);
                var rt = segments[o].rectTransform;
                rt.anchorMin = new Vector2(x, 0f);
                rt.anchorMax = new Vector2(Mathf.Min(1f, x + w), 1f);
                x += w;
            }
            int enemy = total - troops[Owners.Player];
            if (troops[Owners.Player] != shownMine || enemy != shownEnemy)
            {
                shownMine = troops[Owners.Player]; shownEnemy = enemy;
                strengthText.text = $"<color=#B8D6FF>You {shownMine}</color>   ·   <color=#FFB4B4>Enemy {shownEnemy}</color>";
            }
        }
    }

    /// <summary>Pause menu: resume, restart, settings, leave.</summary>
    public class PauseScreen : UiScreen
    {
        protected override bool PopIn => true;

        protected override void Build()
        {
            Scrim();
            var panel = Ui.Panel("Panel", Safe);
            panel.rectTransform.Place(new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(860f, 1160f));
            var p = panel.rectTransform;
            var title = Ui.Label("Title", p, "Paused", Theme.H1);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -60f), new Vector2(700f, 120f), new Vector2(0.5f, 1f));

            float y = -230f;
            void Row(string name, string label, Color c, Action a, Sprite icon)
            {
                var b = Ui.Button(name, p, label, c, a, icon, Theme.H2);
                ((RectTransform)b.transform).Place(new Vector2(0.5f, 1f), new Vector2(0f, y), new Vector2(700f, 170f), new Vector2(0.5f, 1f));
                y -= 200f;
            }
            Row("Resume", "Resume", Theme.Primary, () => Flow.Resume(), UiSprites.Play());
            Row("Restart", "Restart", Theme.Secondary, () => Flow.Ask("Restart battle?", "You start this map again from the beginning.", "Restart", () => Flow.Restart()), UiSprites.Restart());
            Row("Settings", "Settings", Theme.Neutral, () => Flow.OpenSettings(), UiSprites.Gear());
            Row("Leave", "Leave battle", Theme.Bad, () => Flow.LeaveBattle(), UiSprites.Home());
        }
    }

    /// <summary>Victory / defeat card with animated stats and the next step.</summary>
    public class ResultScreen : UiScreen
    {
        protected override bool PopIn => true;

        Text title, subtitle, newBest;
        RectTransform starRow;
        readonly Image[] starImages = new Image[3];
        readonly Text[] goalTexts = new Text[3];
        int starsEarned, starSounded;
        Confetti confetti;
        Text coinText;
        Button doubleCoins;
        int coinsShown;
        public int CoinsShown => coinsShown;

        void DoubleCoins()
        {
            int extra = coinsShown;
            doubleCoins.gameObject.SetActive(false);
            Services.Ads.Show(Services.Ads.DoubleCoins, ok =>
            {
                if (!ok) { Flow.ShowToast("The ad didn't finish, so no bonus this time"); return; }
                Wallet.Add(extra);
                coinsShown += extra;
                coinText.text = "+" + coinsShown;
                Services.AudioService.Instance?.Play(Services.Sfx.Star);
            });
        }
        public bool ConfettiFalling => confetti != null && confetti.Active;
        bool showStars, improved;
        public int StarsShown => showStars ? starsEarned : -1;
        Image rays, emblem;
        readonly List<(Text text, int target, string suffix)> counters = new List<(Text, int, string)>();
        Text timeValue;
        Button primary, secondary;
        Text primaryLabel, secondaryLabel;
        Action primaryAction, secondaryAction;
        float t;
        bool won;

        public bool Won => won;
        public string PrimaryLabel => primaryLabel.text;

        protected override void Build()
        {
            Scrim(new Color(0.03f, 0.05f, 0.1f, 0.78f));
            confetti = Ui.Rect("Confetti", Root).gameObject.AddComponent<Confetti>();
            confetti.Init();
            rays = Ui.Image("Glow", Root, UiSprites.Glow(), new Color(1f, 0.8f, 0.3f, 0.5f));
            rays.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, 640f), new Vector2(1100f, 1100f));

            var panel = Ui.Panel("Panel", Safe);
            panel.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, -110f), new Vector2(940f, 1500f));
            var p = panel.rectTransform;

            emblem = Ui.Image("Emblem", Safe, UiSprites.Emblem(), Theme.Gold);
            emblem.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, 745f), new Vector2(240f, 240f));

            title = Ui.Label("Title", p, "", Theme.Display);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -70f), new Vector2(900f, 150f), new Vector2(0.5f, 1f));
            subtitle = Ui.Label("Subtitle", p, "", Theme.Body, Theme.TextDim, bold: false);
            subtitle.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -220f), new Vector2(860f, 60f), new Vector2(0.5f, 1f));

            // stars: three slots, each with its goal underneath
            starRow = Ui.Rect("Stars", p);
            starRow.Place(new Vector2(0.5f, 1f), new Vector2(0f, -290f), new Vector2(860f, 200f), new Vector2(0.5f, 1f));
            for (int i = 0; i < 3; i++)
            {
                var slot = Ui.Rect("Slot" + i, starRow);
                slot.Place(new Vector2(0.5f, 1f), new Vector2((i - 1) * 286f, 0f), new Vector2(280f, 200f), new Vector2(0.5f, 1f));
                var back = Ui.Image("Empty", slot, UiSprites.Star(), new Color(0f, 0f, 0f, 0.35f));
                back.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, i == 1 ? 0f : -14f), new Vector2(i == 1 ? 130f : 110f, i == 1 ? 130f : 110f), new Vector2(0.5f, 1f));
                var full = Ui.Image("Full", back.transform, UiSprites.Star(), Theme.Gold);
                full.rectTransform.Fill();
                starImages[i] = full;
                var goal = Ui.Label("Goal", slot, "", Theme.Tiny, Theme.TextDim, bold: false);
                goal.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(0f, 0f), new Vector2(276f, 64f), new Vector2(0.5f, 0f));
                goalTexts[i] = goal;
            }
            newBest = Ui.Label("NewBest", p, "New best!", Theme.Small, Theme.Gold);
            newBest.rectTransform.Place(new Vector2(1f, 1f), new Vector2(-40f, -236f), new Vector2(260f, 50f), new Vector2(1f, 1f));
            newBest.alignment = TextAnchor.MiddleRight;

            float y = -510f;
            Text Stat(string label, Sprite icon)
            {
                var row = Ui.Panel("Stat " + label, p, new Color(1f, 1f, 1f, 0.06f), 28);
                row.raycastTarget = false;
                row.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, y), new Vector2(820f, 100f), new Vector2(0.5f, 1f));
                var i = Ui.Image("Icon", row.transform, icon, Theme.TextDim);
                i.rectTransform.Place(new Vector2(0f, 0.5f), new Vector2(30f, 0f), new Vector2(64f, 64f), new Vector2(0f, 0.5f));
                var l = Ui.Label("Label", row.transform, label, Theme.Body, Theme.TextDim, TextAnchor.MiddleLeft, bold: false);
                l.rectTransform.Fill(120, 0, 260, 0);
                var v = Ui.Label("Value", row.transform, "0", Theme.H2, Theme.Text, TextAnchor.MiddleRight);
                v.rectTransform.Fill(500, 0, 36, 0);
                y -= 112f;
                return v;
            }
            timeValue = Stat("Battle time", UiSprites.Clock());
            var captured = Stat("Buildings taken", UiSprites.Flag());
            var defeated = Stat("Enemies defeated", UiSprites.Sword());
            var sent = Stat("Troops sent", UiSprites.Play());
            counters.Add((captured, 0, "")); counters.Add((defeated, 0, "")); counters.Add((sent, 0, ""));

            // coins earned, with an optional rewarded ad to double them
            var coinRow = Ui.Rect("CoinRow", p);
            coinRow.Place(new Vector2(0.5f, 0f), new Vector2(0f, 420f), new Vector2(820f, 96f), new Vector2(0.5f, 0f));
            var ci = Ui.Image("Coin", coinRow, UiSprites.Coin(), Theme.Gold);
            ci.rectTransform.Place(new Vector2(0f, 0.5f), new Vector2(10f, 0f), new Vector2(70f, 70f), new Vector2(0f, 0.5f));
            coinText = Ui.Label("Amount", coinRow, "+0", Theme.H2, Theme.Gold, TextAnchor.MiddleLeft);
            coinText.rectTransform.Place(new Vector2(0f, 0.5f), new Vector2(96f, 0f), new Vector2(300f, 90f), new Vector2(0f, 0.5f));
            doubleCoins = Ui.Button("DoubleCoins", coinRow, "Double it", Theme.Secondary, DoubleCoins, UiSprites.Play(), Theme.Small);
            ((RectTransform)doubleCoins.transform).Place(new Vector2(1f, 0.5f), Vector2.zero, new Vector2(400f, 96f), new Vector2(1f, 0.5f));

            primary = Ui.Button("Primary", p, "Next", Theme.Primary, () => primaryAction?.Invoke(), UiSprites.Play(), Theme.H2);
            ((RectTransform)primary.transform).Place(new Vector2(0.5f, 0f), new Vector2(0f, 230f), new Vector2(820f, 170f), new Vector2(0.5f, 0f));
            primaryLabel = primary.transform.Find("Content/Label").GetComponent<Text>();

            secondary = Ui.Button("Secondary", p, "Replay", Theme.Secondary, () => secondaryAction?.Invoke(), UiSprites.Restart(), Theme.Body);
            ((RectTransform)secondary.transform).Place(new Vector2(0f, 0f), new Vector2(60f, 60f), new Vector2(560f, 140f), new Vector2(0f, 0f));
            secondaryLabel = secondary.transform.Find("Content/Label").GetComponent<Text>();
            var home = Ui.IconButton("Home", p, UiSprites.Home(), Theme.Neutral, () => Flow.ShowMenu());
            ((RectTransform)home.transform).Place(new Vector2(1f, 0f), new Vector2(-60f, 60f), new Vector2(220f, 140f), new Vector2(1f, 0f));
        }

        public void Present(Match m, MatchStats stats, LevelData level, bool tutorial)
        {
            won = m.PlayerWon;
            title.text = won ? "VICTORY" : "DEFEAT";
            title.color = won ? Theme.Gold : Theme.Bad;
            emblem.color = won ? Theme.Gold : new Color(0.55f, 0.58f, 0.66f);
            rays.color = won ? new Color(1f, 0.8f, 0.3f, 0.5f) : new Color(0.9f, 0.3f, 0.3f, 0.25f);
            subtitle.text = level != null ? level.name : "";
            int secs = Mathf.FloorToInt(m.Elapsed);
            timeValue.text = $"{secs / 60}:{secs % 60:00}";
            counters[0] = (counters[0].text, stats?.Captured ?? 0, "");
            counters[1] = (counters[1].text, stats?.EnemiesDefeated ?? 0, "");
            counters[2] = (counters[2].text, stats?.TroopsSent ?? 0, "");

            showStars = level != null && (level.IsCampaign || level.IsDaily);
            starsEarned = won ? Flow.LastStars : 0;
            improved = Flow.LastStarsImproved;
            starRow.gameObject.SetActive(showStars);
            newBest.gameObject.SetActive(false);
            if (showStars)
            {
                var goals = Campaign.StarGoals(level);
                for (int i = 0; i < 3; i++) { goalTexts[i].text = goals[i]; starImages[i].rectTransform.localScale = Vector3.zero; }
            }

            if (won)
            {
                if (tutorial) primaryLabel.text = "Start the campaign";
                else if (level != null && level.IsCampaign) primaryLabel.text = level.campaign >= Campaign.Count ? "All levels" : $"Level {level.campaign + 1}";
                else if (level != null && level.IsDaily) primaryLabel.text = "Back to menu";
                else primaryLabel.text = "Next battle";
                primaryAction = () => Flow.Continue();
                secondaryLabel.text = "Replay";
                secondaryAction = () => Flow.Restart();
            }
            else
            {
                primaryLabel.text = "Try again";
                primaryAction = () => Flow.Restart();
                bool campaignish = level != null && (level.IsCampaign || level.IsDaily);
                secondaryLabel.text = campaignish ? "All levels" : "New map";
                secondaryAction = () =>
                {
                    if (tutorial) Flow.PlayTutorial();
                    else if (campaignish) Flow.ShowLevels();
                    else Flow.PlayQuickBattle();
                };
            }
            t = 0f;
            starSounded = 0;
            if (won) confetti.Burst(); else confetti.Stop();
            coinsShown = Flow.LastCoins;
            coinText.text = "+" + coinsShown;
            coinText.transform.parent.gameObject.SetActive(coinsShown > 0);
            doubleCoins.gameObject.SetActive(coinsShown > 0 && Services.Ads.IsReady); // no ad network, no ad button
        }

        protected override void Update()
        {
            base.Update();
            if (!IsShown) return;
            t += Time.unscaledDeltaTime;
            rays.rectTransform.localRotation = Quaternion.Euler(0, 0, t * 12f);
            float pulse = won ? 1f + Mathf.Sin(t * 2.5f) * 0.04f : 1f;
            rays.rectTransform.localScale = new Vector3(pulse, pulse, 1f);
            float e = Mathf.Clamp01(t / 0.45f);
            float s = Mathf.Lerp(0.5f, 1f, 1f - (1f - e) * (1f - e)) + Mathf.Sin(e * Mathf.PI) * 0.12f;
            emblem.rectTransform.localScale = new Vector3(s, s, 1f);
            // count the numbers up
            float k = Mathf.Clamp01((t - 0.25f) / 0.8f);
            foreach (var c in counters) c.text.text = Mathf.RoundToInt(c.target * (1f - (1f - k) * (1f - k))).ToString();
            // stars pop in one after another
            if (showStars)
                for (int i = 0; i < 3; i++)
                {
                    float st = Mathf.Clamp01((t - 0.45f - i * 0.28f) / 0.3f);
                    // ease out with a little overshoot that settles exactly at 1
                    float sc = i < starsEarned ? Mathf.Sin(st * Mathf.PI * 0.5f) * (1f + 0.3f * Mathf.Sin(st * Mathf.PI)) : 0f;
                    starImages[i].rectTransform.localScale = new Vector3(sc, sc, 1f);
                    if (i < starsEarned && st > 0f && starSounded <= i) { starSounded = i + 1; Services.AudioService.Instance?.Play(Services.Sfx.Star, 0.8f, 0f); Services.Haptics.Tick(); }
                }
            newBest.gameObject.SetActive(showStars && improved && t > 1.3f);
        }

        /// <summary>Jumps the count-up to the final numbers (tests).</summary>
        public void Finish() { t = 10f; Update(); }
    }

    /// <summary>Victory confetti: pooled paper strips that tumble, sway and fade (unscaled time, no input).</summary>
    public class Confetti : MonoBehaviour
    {
        const int Count = 70;
        struct Bit { public RectTransform rt; public Vector2 vel; public float spin, sway, phase, life; }
        readonly Bit[] bits = new Bit[Count];
        RectTransform area;
        float age = -1f;
        public bool Active => age >= 0f;

        static readonly Color[] Palette =
        {
            new Color(1f, 0.8f, 0.2f), new Color(0.3f, 0.6f, 1f), new Color(0.95f, 0.35f, 0.4f),
            new Color(0.4f, 0.85f, 0.45f), new Color(1f, 1f, 1f), new Color(0.75f, 0.45f, 0.95f),
        };

        public void Init()
        {
            area = (RectTransform)transform;
            area.Fill();
            var sprite = UiSprites.Rounded(4);
            for (int i = 0; i < Count; i++)
            {
                var img = Ui.Image("Bit", area, sprite, Palette[i % Palette.Length]);
                img.rectTransform.sizeDelta = new Vector2(18f + (i % 3) * 6f, 30f + (i % 4) * 6f);
                bits[i].rt = img.rectTransform;
                img.gameObject.SetActive(false);
            }
        }

        public void Burst()
        {
            age = 0f;
            var rng = new System.Random(System.Environment.TickCount);
            float w = Mathf.Max(400f, area.rect.width), h = Mathf.Max(400f, area.rect.height);
            for (int i = 0; i < Count; i++)
            {
                ref var b = ref bits[i];
                b.rt.gameObject.SetActive(true);
                var bi = b.rt.GetComponent<Image>(); var bc = bi.color; bc.a = 1f; bi.color = bc; // fully visible again after the last fade
                b.rt.anchorMin = b.rt.anchorMax = new Vector2(0.5f, 0.5f);
                b.rt.anchoredPosition = new Vector2(((float)rng.NextDouble() - 0.5f) * w, h * 0.5f + (float)rng.NextDouble() * h * 0.6f);
                b.vel = new Vector2(((float)rng.NextDouble() - 0.5f) * 160f, -(260f + (float)rng.NextDouble() * 260f));
                b.spin = ((float)rng.NextDouble() - 0.5f) * 720f;
                b.sway = 40f + (float)rng.NextDouble() * 60f;
                b.phase = (float)rng.NextDouble() * 6f;
                b.life = 3.2f + (float)rng.NextDouble() * 1.5f;
            }
        }

        public void Stop()
        {
            age = -1f;
            for (int i = 0; i < Count; i++) if (bits[i].rt != null) bits[i].rt.gameObject.SetActive(false);
        }

        void Update()
        {
            if (age < 0f) return;
            float dt = Time.unscaledDeltaTime;
            age += dt;
            bool any = false;
            for (int i = 0; i < Count; i++)
            {
                ref var b = ref bits[i];
                if (!b.rt.gameObject.activeSelf) continue;
                b.life -= dt;
                if (b.life <= 0f) { b.rt.gameObject.SetActive(false); continue; }
                any = true;
                var p = b.rt.anchoredPosition + b.vel * dt;
                p.x += Mathf.Sin(age * 3f + b.phase) * b.sway * dt;
                b.rt.anchoredPosition = p;
                b.rt.localRotation = Quaternion.Euler(0f, 0f, b.rt.localEulerAngles.z + b.spin * dt);
                // flutter: strips flip edge-on and back as they tumble
                b.rt.localScale = new Vector3(Mathf.Abs(Mathf.Cos(age * 5f + b.phase)) * 0.8f + 0.2f, 1f, 1f);
                var img = b.rt.GetComponent<Image>();
                var c = img.color; c.a = Mathf.Clamp01(b.life / 0.6f); img.color = c;
            }
            if (!any) age = -1f;
        }
    }
}
