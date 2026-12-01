use jni_sys::{jboolean, jclass, jint, jobject, JNIEnv, JNI_FALSE, JNI_TRUE};
use std::slice;

// JetTubeMesh owns one direct buffer: radial triples (double), center/radius rows
// (six doubles), then contiguous layer/ring/side positions (three floats).
#[no_mangle]
pub unsafe extern "system" fn Java_io_github_genichimaruo_singulo_client_JetTubeMesh_expandNative(
    env: *mut JNIEnv,
    _class: jclass,
    buffer: jobject,
    rings: jint,
    sides: jint,
    first_layer: jint,
) -> jboolean {
    if rings < 2 || sides < 3 || !(0..=1).contains(&first_layer) {
        return JNI_FALSE;
    }
    let Some((ptr, capacity)) = (unsafe { crate::direct_buffer(env, buffer) }) else {
        return JNI_FALSE;
    };
    let rings = rings as usize;
    let columns = sides as usize + 1;
    let layers = 3 - first_layer as usize;
    let Some(radial_bytes) = columns.checked_mul(24) else {
        return JNI_FALSE;
    };
    let Some(output) = rings
        .checked_mul(48)
        .and_then(|n| n.checked_add(radial_bytes))
    else {
        return JNI_FALSE;
    };
    let Some(vertices) = rings
        .checked_mul(columns)
        .and_then(|n| n.checked_mul(layers))
    else {
        return JNI_FALSE;
    };
    let Some(bytes) = vertices.checked_mul(12).and_then(|n| n.checked_add(output)) else {
        return JNI_FALSE;
    };
    if bytes > capacity
        || bytes > isize::MAX as usize
        || ptr.is_null()
        || (ptr as usize) % align_of::<f64>() != 0
    {
        return JNI_FALSE;
    }
    // Each slice covers a separate aligned part of the render-thread-owned Java buffer.
    let radials = unsafe { slice::from_raw_parts(ptr.cast::<[f64; 3]>(), columns) };
    let rows = unsafe { slice::from_raw_parts(ptr.add(radial_bytes).cast::<[f64; 6]>(), rings) };
    let positions =
        unsafe { slice::from_raw_parts_mut(ptr.add(output).cast::<[f32; 3]>(), vertices) };
    expand(radials, rows, first_layer as usize, positions);
    JNI_TRUE
}

fn expand(radials: &[[f64; 3]], rows: &[[f64; 6]], first_layer: usize, output: &mut [[f32; 3]]) {
    let mut circles = output.chunks_exact_mut(radials.len());
    for layer in first_layer..3 {
        for (row, circle) in rows.iter().zip(circles.by_ref()) {
            let width = row[3 + layer];
            for (radial, point) in radials.iter().zip(circle) {
                *point = [
                    (row[0] + radial[0] * width) as f32,
                    (row[1] + radial[1] * width) as f32,
                    (row[2] + radial[2] * width) as f32,
                ];
            }
        }
    }
}
