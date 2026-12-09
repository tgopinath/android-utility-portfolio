using System;
using System.Collections.Generic;
using SiegeLines.Core;
using UnityEngine;
using UnityEngine.UI;

namespace SiegeLines.UI
{
    /// <summary>
    /// Base for every screen: built once from code, shown and hidden with a short fade + scale
    /// that runs on unscaled time (so it animates while the game is paused).
    /// </summary>
    public abstract class UiScreen : MonoBehaviour
    {
        public const float FadeTime = 0.18f;

        protected GameFlow Flow;
        protected RectTransform Root;      // full-screen rect
        protected RectTransform Safe;      // inset to the device safe area
        CanvasGroup group;
        float visibleTarget, visible;

        public bool IsShown => visibleTarget > 0.5f;
        public bool IsFullyHidden => visible <= 0f && visibleTarget <= 0f;

        /// <summary>Screens that pop up over others scale in from slightly small.</summary>
        protected virtual bool PopIn => false;

        public void Init(GameFlow flow)
        {
            Flow = flow;
            Root = (RectTransform)transform;
            Root.Fill();
            group = Ui.Group(gameObject);
            Safe = Ui.Rect("Safe", Root);
            Safe.gameObject.AddComponent<SafeArea>();
            Build();
            Safe.SetAsLastSibling(); // content above full-screen backdrops (scrims, shades, glows) added in Build
            SetVisible(0f);
            gameObject.SetActive(false);
        }

        protected abstract void Build();

        /// <summary>Called every time the screen is opened.</summary>
        protected virtual void OnShow() { }
        protected virtual void OnHide() { }

        public void Show()
        {
            gameObject.SetActive(true);
            transform.SetAsLastSibling();
            visibleTarget = 1f;
            group.blocksRaycasts = true;
            group.interactable = true;
            OnShow();
        }

        public void Hide()
        {
            if (!gameObject.activeSelf) return;
            visibleTarget = 0f;
            group.blocksRaycasts = false;
            group.interactable = false;
            OnHide();
        }

        /// <summary>Skips the animation (tests, first frame).</summary>
        public void Snap() { SetVisible(visibleTarget); if (visibleTarget <= 0f) gameObject.SetActive(false); }

        void SetVisible(float v)
        {
            visible = v;
            group.alpha = v;
            if (PopIn)
            {
                float s = Mathf.Lerp(0.92f, 1f, 1f - (1f - v) * (1f - v));
                Safe.localScale = new Vector3(s, s, 1f);
            }
        }

        protected virtual void Update()
        {
            if (!Mathf.Approximately(visible, visibleTarget))
            {
                SetVisible(Mathf.MoveTowards(visible, visibleTarget, Time.unscaledDeltaTime / FadeTime));
                if (visible <= 0f && visibleTarget <= 0f) gameObject.SetActive(false);
            }
        }

        // ───────────────────────────── shared widgets ─────────────────────────────

        /// <summary>Dark scrim covering the whole screen (blocks taps to the map).</summary>
        protected Image Scrim(Color? c = null)
        {
            var img = Ui.Image("Scrim", Root, null, c ?? Theme.Scrim, raycast: true);
            img.rectTransform.Fill();
            img.transform.SetAsFirstSibling();
            return img;
        }

        /// <summary>Row of mutually exclusive chips. Returns a setter that updates the highlight.</summary>
        protected Action<int> Chips(string name, RectTransform parent, string[] options, int selected, Action<int> onPick,
                                    Vector2 pos, float width, float height = 120f, int fontSize = Theme.Body)
        {
            var row = Ui.Rect(name, parent);
            row.Place(new Vector2(0.5f, 1f), pos, new Vector2(width, height), new Vector2(0.5f, 1f));
            var buttons = new List<Image>();
            float gap = 18f;
            float w = (width - gap * (options.Length - 1)) / options.Length;
            Action<int> highlight = null;
            for (int i = 0; i < options.Length; i++)
            {
                int k = i;
                var b = Ui.Button($"{name}.{options[i]}", row, options[i], Theme.Neutral, () => { onPick(k); highlight(k); }, fontSize: fontSize);
                ((RectTransform)b.transform).Place(new Vector2(0f, 0.5f), new Vector2(i * (w + gap), 0f), new Vector2(w, height), new Vector2(0f, 0.5f));
                buttons.Add((Image)b.targetGraphic);
            }
            highlight = k => { for (int i = 0; i < buttons.Count; i++) buttons[i].color = i == k ? Theme.Primary : Theme.Neutral; };
            highlight(selected);
            return highlight;
        }

        protected Text SectionLabel(RectTransform parent, string text, Vector2 pos, float width)
        {
            var t = Ui.Label("Label " + text, parent, text, Theme.Small, Theme.TextDim, TextAnchor.MiddleLeft);
            t.rectTransform.Place(new Vector2(0.5f, 1f), pos, new Vector2(width, 60f), new Vector2(0.5f, 1f));
            return t;
        }
    }

    /// <summary>Keeps a rect inside the device safe area (notches, rounded corners, gesture bar).</summary>
    public class SafeArea : MonoBehaviour
    {
        Rect applied;
        Vector2Int screen;
        RectTransform rt;

        void Awake() { rt = (RectTransform)transform; Apply(); }
        void Update() { if (Screen.safeArea != applied || screen.x != Screen.width || screen.y != Screen.height) Apply(); }

        void Apply()
        {
            applied = Screen.safeArea;
            screen = new Vector2Int(Screen.width, Screen.height);
            if (Screen.width <= 0 || Screen.height <= 0) { rt.Fill(); return; }
            var min = applied.position;
            var max = applied.position + applied.size;
            min.x /= Screen.width; min.y /= Screen.height;
            max.x /= Screen.width; max.y /= Screen.height;
            rt.anchorMin = min; rt.anchorMax = max;
            rt.offsetMin = rt.offsetMax = Vector2.zero;
            rt.pivot = new Vector2(0.5f, 0.5f);
        }
    }

    /// <summary>Short message that slides up near the bottom and fades (unscaled time).</summary>
    public class Toast : MonoBehaviour
    {
        Text text;
        CanvasGroup group;
        RectTransform rt;
        float life;
        public string Current => life > 0f ? text.text : null;

        public static Toast Create(Transform parent)
        {
            var bg = Ui.Panel("Toast", parent, new Color(0.06f, 0.08f, 0.15f, 0.88f), 36);
            bg.raycastTarget = false;
            bg.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(0f, 360f), new Vector2(860f, 116f));
            var t = bg.gameObject.AddComponent<Toast>();
            t.rt = bg.rectTransform;
            t.group = Ui.Group(bg.gameObject);
            t.group.blocksRaycasts = false;
            t.text = Ui.Label("Text", bg.transform, "", Theme.Body);
            t.text.rectTransform.Fill(24, 8, 24, 8);
            t.group.alpha = 0f;
            return t;
        }

        public void Show(string message, float seconds = 1.8f)
        {
            text.text = message;
            life = seconds;
            Services.AudioService.Instance?.Play(Services.Sfx.Toast, 0.5f);
            transform.SetAsLastSibling();
        }

        void Update()
        {
            if (life <= 0f) { group.alpha = 0f; return; }
            life -= Time.unscaledDeltaTime;
            float a = Mathf.Clamp01(life / 0.3f) * Mathf.Clamp01((1.9f - life) / 0.15f + 1f);
            group.alpha = Mathf.Clamp01(a);
            rt.anchoredPosition = new Vector2(0f, 360f + (1f - Mathf.Clamp01(group.alpha)) * -30f);
        }
    }
}
