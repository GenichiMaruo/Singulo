#version 330
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// 夜空の銀河を最遠面に置く（GlowDepth.SKY_COLOR_FAR）
in vec3 Position;
in vec4 Color;

out vec4 vertexColor;

void main() {
    vec4 position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    gl_Position = position.xyww;
    vertexColor = Color;
}
