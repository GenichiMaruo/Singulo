#version 330
layout(std140) uniform VolumeData {
    mat4 InvProj;
    vec4 DepthParams;
    vec4 Center;
    vec4 AxisX;
    vec4 AxisY;
    vec4 Shape;
    vec4 Extra;
    vec4 Rect;
};
out vec2 texCoord;
void main() {
    vec2 corner = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    texCoord = mix(Rect.xy, Rect.zw, corner);
    gl_Position = vec4(texCoord * 2.0 - 1.0, 0.0, 1.0);
}
