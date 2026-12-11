#version 150

// 画面全体を覆う三角形（GlowDepth の雲を含む奥行き）
in vec3 Position;

void main() {
    gl_Position = vec4(Position, 1.0);
}
