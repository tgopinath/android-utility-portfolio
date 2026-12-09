// Scrolling arrow line used for troop routes and the drag preview.
Shader "SiegeLines/Line"
{
    Properties
    {
        _MainTex ("Arrows", 2D) = "white" {}
        _Color ("Color", Color) = (1,1,1,1)
        _Speed ("Scroll Speed", Float) = 1.5
    }
    SubShader
    {
        Tags { "Queue"="Transparent" "RenderType"="Transparent" "IgnoreProjector"="True" }
        Blend SrcAlpha OneMinusSrcAlpha
        ZWrite Off
        Cull Off
        Pass
        {
            CGPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #include "UnityCG.cginc"

            sampler2D _MainTex;
            float4 _MainTex_ST;
            fixed4 _Color;
            float _Speed;

            struct appdata { float4 vertex : POSITION; float2 uv : TEXCOORD0; fixed4 color : COLOR; };
            struct v2f { float4 pos : SV_POSITION; float2 uv : TEXCOORD0; fixed4 color : COLOR; };

            v2f vert (appdata v)
            {
                v2f o;
                o.pos = UnityObjectToClipPos(v.vertex);
                o.uv = v.uv;
                o.uv.x -= _Time.y * _Speed;
                o.color = v.color;
                return o;
            }

            fixed4 frag (v2f i) : SV_Target
            {
                fixed4 t = tex2D(_MainTex, i.uv);
                // texture: R = arrow mask, A = band mask
                fixed3 c = lerp(_Color.rgb * i.color.rgb, fixed3(1,1,1), t.r); // base takes the per-line vertex colour
                return fixed4(c, t.a * _Color.a * i.color.a);
            }
            ENDCG
        }
    }
}
