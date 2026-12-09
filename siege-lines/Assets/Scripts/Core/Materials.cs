using System.Collections.Generic;
using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>Creates and caches the handful of runtime materials the game uses.</summary>
    public static class Materials
    {
        static readonly int TeamColorId = Shader.PropertyToID("_TeamColor");
        static readonly int ColorId = Shader.PropertyToID("_Color");

        static Material lowPoly, unlitFx, line;
        static readonly Dictionary<int, Material> teamMaterials = new Dictionary<int, Material>();
        static Texture2D arrowTexture;

        public static int TeamColorProperty => TeamColorId;
        public static int ColorProperty => ColorId;

        static Shader Find(string name)
        {
            var s = Shader.Find(name);
            if (s == null)
            {
                Debug.LogError($"[SiegeLines] Shader '{name}' not found. It must live in a Resources folder.");
                s = Shader.Find("Unlit/Color");
            }
            return s;
        }

        /// <summary>Shared lit material. Per-object team colour goes through a MaterialPropertyBlock.</summary>
        public static Material LowPoly
        {
            get
            {
                if (lowPoly == null) lowPoly = new Material(Find("SiegeLines/LowPoly")) { name = "LowPoly", enableInstancing = true };
                return lowPoly;
            }
        }

        /// <summary>One instancing-enabled material per owner, used for soldiers drawn with DrawMeshInstanced.</summary>
        public static Material ForOwner(int owner)
        {
            if (teamMaterials.TryGetValue(owner, out var m) && m != null) return m;
            m = new Material(Find("SiegeLines/LowPoly")) { name = "Team" + owner, enableInstancing = true };
            m.SetColor(TeamColorId, Owners.ColorOf(owner));
            teamMaterials[owner] = m;
            return m;
        }

        /// <summary>Re-tints a cached team material after its colour changed.</summary>
        public static void RefreshOwner(int owner)
        {
            if (teamMaterials.TryGetValue(owner, out var m) && m != null) m.SetColor(TeamColorId, Owners.ColorOf(owner));
        }

        public static Material UnlitFx
        {
            get
            {
                if (unlitFx == null) unlitFx = new Material(Find("SiegeLines/UnlitFx")) { name = "UnlitFx", enableInstancing = true };
                return unlitFx;
            }
        }

        public static Material NewUnlit(Color c)
        {
            var m = new Material(UnlitFx);
            m.SetColor(ColorId, c);
            return m;
        }

        /// <summary>New line material instance (each route line has its own colour).</summary>
        public static Material NewLine(Color c)
        {
            if (line == null)
            {
                line = new Material(Find("SiegeLines/Line")) { name = "Line" };
                line.mainTexture = ArrowTexture;
            }
            var m = new Material(line);
            m.SetColor(ColorId, c);
            return m;
        }

        /// <summary>Procedural chevron texture: R = white arrow, A = band coverage.</summary>
        public static Texture2D ArrowTexture
        {
            get
            {
                if (arrowTexture != null) return arrowTexture;
                const int w = 64, h = 32;
                arrowTexture = new Texture2D(w, h, TextureFormat.RGBA32, false)
                {
                    wrapMode = TextureWrapMode.Repeat,
                    filterMode = FilterMode.Bilinear,
                    name = "ArrowTex"
                };
                var px = new Color[w * h];
                for (int y = 0; y < h; y++)
                {
                    float v = (y + 0.5f) / h;              // 0..1 across the line
                    float dv = Mathf.Abs(v - 0.5f) * 2f;   // 0 centre .. 1 edge
                    float band = Mathf.Clamp01((1f - dv) * 6f);
                    for (int x = 0; x < w; x++)
                    {
                        float u = (x + 0.5f) / w;
                        // chevron pointing +u: distance to the "<" shape centred at u = 0.5
                        float chevron = Mathf.Abs((u - 0.35f) - (0.5f - dv * 0.5f) * 0.45f);
                        float arrow = dv < 0.55f ? Mathf.Clamp01(1f - chevron * 14f) : 0f;
                        px[y * w + x] = new Color(arrow, 0, 0, band * 0.95f);
                    }
                }
                arrowTexture.SetPixels(px);
                arrowTexture.Apply(false, true);
                return arrowTexture;
            }
        }
    }
}
