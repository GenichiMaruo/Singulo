#version 150

in vec3 Position;
in vec2 UV0;

// 描く範囲で重ねる、透ける地形の深度バッファの値（x 以上 y 未満）
flat out vec2 terrainRange;

void main() {
    gl_Position = vec4(Position, 1.0);
    terrainRange = UV0;
}
