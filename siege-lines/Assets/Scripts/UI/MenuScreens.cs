using System;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;
using UnityEngine.UI;

namespace SiegeLines.UI
{
    /// <summary>Opening card: the emblem pops in, the title rises, then it fades to the menu. Tap to skip.</summary>
    public class SplashScreen : UiScreen
    {
        public const float Duration = 2.1f;
        RectTransform emblem, title, tagline;
        CanvasGroup titleGroup, tagGroup;
        float t;
        bool done;

        protected override void Build()
        {
            var bg = Ui.Image("Background", Root, null, new Color(0.07f, 0.10f, 0.19f), raycast: true);
            bg.rectTransform.Fill();
            var glow = Ui.Image("Glow", Root, UiSprites.Glow(), new Color(0.35f, 0.55f, 1f, 0.35f));
            glow.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, 160f), new Vector2(1300f, 1300f));
            bg.gameObject.AddComponent<Button>().onClick.AddListener(Skip);
            bg.gameObject.AddComponent<UiAction>().Action = Skip;

            emblem = Ui.Image("Emblem", Safe, UiSprites.Emblem(), Theme.Gold).rectTransform;
            emblem.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, 220f), new Vector2(420f, 420f));

            var tt = Ui.Label("Title", Safe, "SIEGE LINES", Theme.Display);
            tt.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, -110f), new Vector2(1000f, 160f));
            title = tt.rectTransform;
            titleGroup = Ui.Group(tt.gameObject);

            var tg = Ui.Label("Tagline", Safe, "Command the lines. Take the land.", Theme.Small, Theme.TextDim, bold: false);
            tg.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, -220f), new Vector2(1000f, 60f));
            tagline = tg.rectTransform;
            tagGroup = Ui.Group(tg.gameObject);
        }

        protected override void OnShow() { t = 0f; done = false; }

        public void Skip()
        {
            if (done) return;
            done = true;
            Flow.ShowMenuFromSplash();
        }

        protected override void Update()
        {
            base.Update();
            if (!IsShown) return;
            t += Time.unscaledDeltaTime;
            // emblem: overshoot pop
            float e = Mathf.Clamp01(t / 0.55f);
            float pop = e < 1f ? 1f + Mathf.Sin(e * Mathf.PI) * 0.18f * (1f - e) : 1f;
            float s = Mathf.SmoothStep(0.4f, 1f, e) * pop;
            emblem.localScale = new Vector3(s, s, 1f);
            emblem.localRotation = Quaternion.Euler(0, 0, (1f - e) * -12f);
            // title and tagline rise in
            float k = Mathf.Clamp01((t - 0.35f) / 0.45f);
            titleGroup.alpha = k;
            title.anchoredPosition = new Vector2(0f, -110f - (1f - k) * 40f);
            float k2 = Mathf.Clamp01((t - 0.7f) / 0.45f);
            tagGroup.alpha = k2;
            tagline.anchoredPosition = new Vector2(0f, -220f - (1f - k2) * 30f);
            if (t >= Duration) Skip();
        }
    }

    /// <summary>Main menu over a live AI-vs-AI battle: title, Play, difficulty, how to play, settings.</summary>
    public class MenuScreen : UiScreen
    {
        Text playSub, dailyLabel, trophyBadge;
        Button gift;
        RectTransform playButton;
        PressFeel playFeel;
        float t;

        protected override void Build()
        {
            // scrims so text reads over the moving battle
            var top = Ui.Image("TopShade", Root, UiSprites.Gradient(0f, 0.85f), Theme.Ink);
            top.rectTransform.Place(new Vector2(0.5f, 1f), Vector2.zero, new Vector2(0f, 900f));
            top.rectTransform.anchorMin = new Vector2(0f, 1f); top.rectTransform.anchorMax = new Vector2(1f, 1f);
            var bottom = Ui.Image("BottomShade", Root, UiSprites.Gradient(0.92f, 0f), Theme.Ink);
            bottom.rectTransform.Place(new Vector2(0.5f, 0f), Vector2.zero, new Vector2(0f, 1100f));
            bottom.rectTransform.anchorMin = new Vector2(0f, 0f); bottom.rectTransform.anchorMax = new Vector2(1f, 0f);

            var emblem = Ui.Image("Emblem", Safe, UiSprites.Emblem(), Theme.Gold);
            emblem.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -110f), new Vector2(200f, 200f), new Vector2(0.5f, 1f));
            var title = Ui.Label("Title", Safe, "SIEGE LINES", Theme.Display);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -320f), new Vector2(1000f, 150f), new Vector2(0.5f, 1f));
            var sub = Ui.Label("Subtitle", Safe, "Drag. Send. Conquer.", Theme.Small, Theme.TextDim, bold: false);
            sub.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -465f), new Vector2(1000f, 60f), new Vector2(0.5f, 1f));

            // bottom block, laid out upward from the safe bottom edge
            var block = Ui.Rect("Actions", Safe);
            block.Place(new Vector2(0.5f, 0f), new Vector2(0f, 80f), new Vector2(900f, 760f), new Vector2(0.5f, 0f));

            var play = Ui.Button("Play", block, "PLAY", Theme.Primary, () => Flow.PlayNext(), UiSprites.Play(), Theme.H1);
            playButton = (RectTransform)play.transform;
            playButton.Place(new Vector2(0.5f, 1f), new Vector2(0f, 0f), new Vector2(760f, 220f), new Vector2(0.5f, 1f));
            playSub = Ui.Label("PlaySub", block, "", Theme.Small, Theme.TextDim, bold: false);
            playSub.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -232f), new Vector2(900f, 56f), new Vector2(0.5f, 1f));

            // other ways to play
            float w = (900f - 2 * 20f) / 3f;
            Button Mode(string name, string label, Sprite icon, Color c, System.Action a, int i)
            {
                var b = Ui.Button(name, block, "", c, a);
                ((RectTransform)b.transform).Place(new Vector2(0f, 1f), new Vector2(i * (w + 20f), -310f), new Vector2(w, 190f), new Vector2(0f, 1f));
                var content = b.transform.Find("Content");
                var ic = Ui.Image("Icon", content, icon, Theme.Text);
                ic.preserveAspect = true;
                ic.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -10f), new Vector2(70f, 70f), new Vector2(0.5f, 1f));
                // reuse the button's own label, restyled under the icon
                var l = content.Find("Label").GetComponent<Text>();
                l.text = label;
                l.fontSize = Theme.Small;
                l.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(0f, 8f), new Vector2(w - 20f, 60f), new Vector2(0.5f, 0f));
                return b;
            }
            Mode("Levels", "Levels", UiSprites.Flag(), Theme.Secondary, () => Flow.ShowLevels(), 0);
            Mode("QuickBattle", "Quick battle", UiSprites.Sword(), Theme.Secondary, () => Flow.PlayQuickBattle(), 1);
            var daily = Mode("Daily", "Daily", UiSprites.Calendar(), Theme.Secondary, () => Flow.PlayDaily(), 2);
            dailyLabel = daily.transform.Find("Content/Label").GetComponent<Text>();

            // bottom row: trophies, shop, how to play, settings
            float bw = (900f - 3 * 20f) / 4f;
            Button Small(string name, string label, Sprite icon, Color c, System.Action a, int i)
            {
                var b = Ui.Button(name, block, "", c, a);
                ((RectTransform)b.transform).Place(new Vector2(0f, 0f), new Vector2(i * (bw + 20f), 0f), new Vector2(bw, 150f), new Vector2(0f, 0f));
                var content = b.transform.Find("Content");
                var ic = Ui.Image("Icon", content, icon, Theme.Text);
                ic.preserveAspect = true;
                ic.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -4f), new Vector2(60f, 60f), new Vector2(0.5f, 1f));
                var l = content.Find("Label").GetComponent<Text>();
                l.text = label; l.fontSize = Theme.Tiny;
                l.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(0f, 2f), new Vector2(bw - 10f, 44f), new Vector2(0.5f, 0f));
                return b;
            }
            var trophies = Small("Trophies", "Trophies", UiSprites.Trophy(), Theme.Neutral, () => Flow.ShowTrophies(), 0);
            Small("Shop", "Shop", UiSprites.Shop(), Theme.Neutral, () => Flow.ShowShop(), 1);
            Small("HowToPlay", "How to play", UiSprites.Question(), Theme.Neutral, () => Flow.PlayTutorial(), 2);
            Small("Settings", "Settings", UiSprites.Gear(), Theme.Neutral, () => Flow.OpenSettings(), 3);
            var badge = Ui.Image("Badge", trophies.transform, UiSprites.Circle(), Theme.Bad);
            badge.rectTransform.Place(new Vector2(1f, 1f), new Vector2(6f, 6f), new Vector2(54f, 54f), new Vector2(1f, 1f));
            trophyBadge = Ui.Label("Count", badge.transform, "", Theme.Tiny);
            trophyBadge.rectTransform.Fill();

            CoinPill.Create(Safe, new Vector2(1f, 1f), new Vector2(-28f, -40f));
            gift = Ui.Button("Gift", Safe, "", Theme.Primary, () => Flow.OpenDailyReward(), UiSprites.Calendar());
            ((RectTransform)gift.transform).Place(new Vector2(0f, 1f), new Vector2(28f, -28f), new Vector2(150f, 150f), new Vector2(0f, 1f));

            var version = Ui.Label("Version", Root, "v" + GameConfig.Version, Theme.Tiny, new Color(1, 1, 1, 0.45f), bold: false, shadow: false);
            version.rectTransform.Place(new Vector2(1f, 0f), new Vector2(-24f, 16f), new Vector2(300f, 44f), new Vector2(1f, 0f));
            version.alignment = TextAnchor.LowerRight;
        }

        protected override void OnShow()
        {
            t = 0f;
            Refresh();
        }

        public void Refresh()
        {
            if (!Settings.TutorialDone) playSub.text = "Start with a short training battle";
            else if (Progress.CampaignComplete) playSub.text = $"Campaign complete! {Progress.TotalStars}/{Campaign.Count * 3} stars";
            else
            {
                int n = Progress.NextLevel;
                playSub.text = $"Level {n}  ·  {Campaign.WorldNames[Campaign.WorldOf(n)]}";
            }
            var today = System.DateTime.Now;
            gift.gameObject.SetActive(DailyReward.CanClaim(today)); // the login reward waits here if the popup was closed
            int claimable = Achievements.Claimable;
            trophyBadge.transform.parent.gameObject.SetActive(claimable > 0);
            trophyBadge.text = claimable.ToString();
            int streak = Progress.CurrentStreak(today);
            dailyLabel.text = Progress.DailyDone(today) ? $"Won · day {streak}" : streak > 0 ? $"Daily · day {streak}" : "Daily";
        }

        protected override void Update()
        {
            base.Update();
            if (!IsShown) return;
            t += Time.unscaledDeltaTime;
            // gentle "breathing" on the main call to action
            if (playFeel == null) playFeel = playButton.GetComponent<PressFeel>();
            playFeel.Pulse = 1f + Mathf.Sin(t * 3.2f) * 0.02f;
        }
    }

    /// <summary>Settings panel: difficulty, send amount, range ring, tutorial replay, reset.</summary>
    public class SettingsScreen : UiScreen
    {
        protected override bool PopIn => true;
        Action<int> diff, send, range;
        Button sound, music, vibration;

        static void Paint(Button b, bool on, string label)
        {
            ((Image)b.targetGraphic).color = on ? Theme.Primary : Theme.Neutral;
            b.transform.Find("Content/Label").GetComponent<Text>().text = label + (on ? " on" : " off");
        }

        protected override void Build()
        {
            Scrim().gameObject.AddComponent<Button>().onClick.AddListener(Hide);
            Root.Find("Scrim").gameObject.AddComponent<UiAction>().Action = Hide;

            var panel = Ui.Panel("Panel", Safe);
            panel.rectTransform.Place(new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(980f, 1640f));
            var p = panel.rectTransform;

            var title = Ui.Label("Title", p, "Settings", Theme.H1);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -50f), new Vector2(800f, 110f), new Vector2(0.5f, 1f));
            var close = Ui.IconButton("Close", p, UiSprites.Close(), Theme.Bad, Hide);
            ((RectTransform)close.transform).Place(new Vector2(1f, 1f), new Vector2(-36f, -40f), new Vector2(130f, 130f), new Vector2(1f, 1f));

            const float w = 860f;
            SectionLabel(p, "SOUND", new Vector2(0f, -180f), w);
            float tw = (w - 2 * 18f) / 3f;
            Button Toggle(string name, int i, System.Func<bool> get, System.Action<bool> set, string label)
            {
                Button b = null;
                b = Ui.Button(name, p, label, Theme.Primary, () => { set(!get()); Paint(b, get(), label); }, fontSize: Theme.Small);
                ((RectTransform)b.transform).Place(new Vector2(0.5f, 1f), new Vector2(-w / 2f + i * (tw + 18f), -245f), new Vector2(tw, 120f), new Vector2(0f, 1f));
                return b;
            }
            sound = Toggle("Sound", 0, () => Settings.Sound, v => Settings.Sound = v, "Sound");
            music = Toggle("Music", 1, () => Settings.Music, v => Settings.Music = v, "Music");
            vibration = Toggle("Vibration", 2, () => Settings.Vibration, v => Settings.Vibration = v, "Vibration");
            SectionLabel(p, "QUICK BATTLE DIFFICULTY", new Vector2(0f, -400f), w);
            diff = Chips("Difficulty", p, new[] { "Easy", "Medium", "Hard" }, (int)Settings.Difficulty,
                i => { Settings.Difficulty = (Difficulty)i; if (Flow.Menu != null) Flow.Menu.Refresh(); }, new Vector2(0f, -465f), w);

            SectionLabel(p, "TROOPS SENT PER DRAG", new Vector2(0f, -630f), w);
            var fr = GameConfig.SendFractions;
            var labels = new string[fr.Length];
            for (int i = 0; i < fr.Length; i++) labels[i] = Mathf.RoundToInt(fr[i] * 100) + "%";
            send = Chips("SendAmount", p, labels, Settings.SendIndex, i =>
            {
                Settings.SendIndex = i;
                if (Flow.Matches.Controls != null && !Flow.Matches.IsAttract) Flow.Matches.Controls.SendFraction = Settings.SendFraction;
                if (Flow.Hud != null) Flow.Hud.RefreshSend();
            }, new Vector2(0f, -695f), w);

            SectionLabel(p, "SHOW SEND RANGE WHILE HOLDING", new Vector2(0f, -860f), w);
            range = Chips("ShowRange", p, new[] { "On", "Off" }, Settings.ShowRange ? 0 : 1, i =>
            {
                Settings.ShowRange = i == 0;
                if (Flow.Matches.Controls != null) Flow.Matches.Controls.ShowRange = Settings.ShowRange;
            }, new Vector2(0f, -925f), w);

            var tut = Ui.Button("ReplayTutorial", p, "Replay tutorial", Theme.Secondary, () =>
            {
                Settings.TutorialDone = false;
                if (Flow.Menu != null) Flow.Menu.Refresh();
                Flow.ShowToast("The training battle plays next time you press Play");
            }, UiSprites.Question(), Theme.Body);
            ((RectTransform)tut.transform).Place(new Vector2(0.5f, 1f), new Vector2(0f, -1120f), new Vector2(w, 140f), new Vector2(0.5f, 1f));

            var reset = Ui.Button("ResetAll", p, "Reset everything", Theme.Neutral, () =>
                Flow.Ask("Reset everything?", "Settings, tutorial and battle count go back to a fresh install.", "Reset", () =>
                {
                    Settings.ResetAll();
                    Sync();
                    if (Flow.Menu != null) Flow.Menu.Refresh();
                    Flow.ShowToast("Everything was reset");
                }), UiSprites.Restart(), Theme.Body);
            ((RectTransform)reset.transform).Place(new Vector2(0.5f, 1f), new Vector2(0f, -1290f), new Vector2(w, 140f), new Vector2(0.5f, 1f));

            var ver = Ui.Label("Version", p, $"Siege Lines v{GameConfig.Version}", Theme.Tiny, Theme.TextDim, bold: false, shadow: false);
            ver.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(0f, 40f), new Vector2(w, 50f), new Vector2(0.5f, 0f));
        }

        protected override void OnShow() => Sync();

        void Sync()
        {
            diff((int)Settings.Difficulty);
            send(Settings.SendIndex);
            range(Settings.ShowRange ? 0 : 1);
            Paint(sound, Settings.Sound, "Sound");
            Paint(music, Settings.Music, "Music");
            Paint(vibration, Settings.Vibration, "Vibration");
        }
    }

    /// <summary>Yes/No question over anything else.</summary>
    public class ConfirmDialog : UiScreen
    {
        protected override bool PopIn => true;
        Text title, body, yesLabel, noLabel;
        Action onYes, onNo;

        protected override void Build()
        {
            var scrim = Scrim(new Color(0.03f, 0.04f, 0.08f, 0.8f));
            scrim.gameObject.AddComponent<Button>().onClick.AddListener(Cancel);
            scrim.gameObject.AddComponent<UiAction>().Action = Cancel;

            var panel = Ui.Panel("Panel", Safe);
            panel.rectTransform.Place(new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(900f, 640f));
            var p = panel.rectTransform;
            title = Ui.Label("Title", p, "", Theme.H2);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -60f), new Vector2(800f, 100f), new Vector2(0.5f, 1f));
            body = Ui.Label("Body", p, "", Theme.Body, Theme.TextDim, bold: false);
            body.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -180f), new Vector2(780f, 200f), new Vector2(0.5f, 1f));

            var no = Ui.Button("No", p, "Cancel", Theme.Neutral, Cancel, fontSize: Theme.Body);
            ((RectTransform)no.transform).Place(new Vector2(0f, 0f), new Vector2(50f, 50f), new Vector2(380f, 150f), new Vector2(0f, 0f));
            var yes = Ui.Button("Yes", p, "OK", Theme.Primary, Accept, fontSize: Theme.Body);
            ((RectTransform)yes.transform).Place(new Vector2(1f, 0f), new Vector2(-50f, 50f), new Vector2(380f, 150f), new Vector2(1f, 0f));
            yesLabel = yes.GetComponentInChildren<Text>();
            noLabel = no.GetComponentInChildren<Text>();
        }

        public void Open(string t, string b, string yes, Action onYes, Action onNo, string no = "Cancel")
        {
            title.text = t; body.text = b; yesLabel.text = yes; noLabel.text = no;
            this.onYes = onYes; this.onNo = onNo;
            Show();
        }

        public void Accept()
        {
            var a = onYes; onYes = onNo = null;
            Hide();
            a?.Invoke();
        }

        public void Cancel()
        {
            var a = onNo; onYes = onNo = null;
            Hide();
            a?.Invoke();
        }
    }
}
