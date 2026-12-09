// Flat-shaded low-poly shader (built-in render pipeline).
// Vertex colour alpha = 1 -> fixed colour, alpha = 0 -> colour is multiplied by _TeamColor.
Shader "SiegeLines/LowPoly"
{
    Properties
    {
        _TeamColor ("Team Color", Color) = (1,1,1,1)
        _Tint ("Tint", Color) = (1,1,1,1)
        _Flash ("Flash", Range(0,1)) = 0
    }
    SubShader
    {
        Tags { "RenderType"="Opaque" "Queue"="Geometry" }

        Pass
        {
            Tags { "LightMode"="ForwardBase" }
            CGPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #pragma multi_compile_fwdbase
            #pragma multi_compile_instancing
            #include "UnityCG.cginc"
            #include "Lighting.cginc"
            #include "AutoLight.cginc"

            fixed4 _TeamColor;
            fixed4 _Tint;
            float _Flash;

            struct appdata
            {
                float4 vertex : POSITION;
                float3 normal : NORMAL;
                fixed4 color : COLOR;
                UNITY_VERTEX_INPUT_INSTANCE_ID
            };

            struct v2f
            {
                float4 pos : SV_POSITION;
                fixed4 col : COLOR0;
                float3 nrm : TEXCOORD0;
                SHADOW_COORDS(1)
            };

            v2f vert (appdata v)
            {
                v2f o;
                UNITY_SETUP_INSTANCE_ID(v);
                o.pos = UnityObjectToClipPos(v.vertex);
                o.nrm = UnityObjectToWorldNormal(v.normal);
                fixed3 baseCol = lerp(v.color.rgb * _TeamColor.rgb, v.color.rgb, v.color.a);
                o.col = fixed4(baseCol * _Tint.rgb, 1);
                TRANSFER_SHADOW(o)
                return o;
            }

            fixed4 frag (v2f i) : SV_Target
            {
                float3 n = normalize(i.nrm);
                float ndl = saturate(dot(n, _WorldSpaceLightPos0.xyz));
                float atten = SHADOW_ATTENUATION(i);
                float light = 0.58 + 0.42 * ndl * lerp(0.55, 1.0, atten);
                fixed3 amb = ShadeSH9(float4(n, 1)) * 0.25;
                fixed3 c = i.col.rgb * (light * _LightColor0.rgb + amb);
                c = lerp(c, fixed3(1,1,1), _Flash);
                return fixed4(c, 1);
            }
            ENDCG
        }

        Pass
        {
            Tags { "LightMode"="ShadowCaster" }
            CGPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #pragma multi_compile_shadowcaster
            #pragma multi_compile_instancing
            #include "UnityCG.cginc"

            struct v2f { V2F_SHADOW_CASTER; };

            v2f vert (appdata_base v)
            {
                v2f o;
                UNITY_SETUP_INSTANCE_ID(v);
                TRANSFER_SHADOW_CASTER_NORMALOFFSET(o)
                return o;
            }

            float4 frag (v2f i) : SV_Target
            {
                SHADOW_CASTER_FRAGMENT(i)
            }
            ENDCG
        }
    }
    FallBack Off
}
