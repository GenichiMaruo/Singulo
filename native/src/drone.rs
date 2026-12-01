use jni_sys::{jboolean, jdouble, jint, jlong, jlongArray, jmethodID, jobject, jvalue, JNIEnv};
use std::ptr;

type Pos = [i32; 3];
const STEPS: [Pos; 10] = [
    [1, 0, 0],
    [-1, 0, 0],
    [0, 0, 1],
    [0, 0, -1],
    [0, 1, 0],
    [0, -1, 0],
    [1, 0, 1],
    [1, 0, -1],
    [-1, 0, 1],
    [-1, 0, -1],
];

struct World {
    env: *mut JNIEnv,
    receiver: jobject,
    passable: jmethodID,
    sky: jmethodID,
}

impl World {
    unsafe fn new(env: *mut JNIEnv, receiver: jobject) -> Option<Self> {
        let api = (*env).as_ref()?;
        let class = api.GetObjectClass?(env, receiver);
        if class.is_null() {
            return None;
        }
        let method = api.GetMethodID?;
        let passable = method(
            env,
            class,
            b"passableTile\0".as_ptr().cast(),
            b"(III)J\0".as_ptr().cast(),
        );
        if passable.is_null() {
            return None;
        }
        let sky = method(
            env,
            class,
            b"skyHeight\0".as_ptr().cast(),
            b"(II)I\0".as_ptr().cast(),
        );
        if sky.is_null() {
            return None;
        }
        Some(Self {
            env,
            receiver,
            passable,
            sky,
        })
    }

    fn tile(&self, p: Pos) -> Result<u64, ()> {
        let args = p.map(|i| jvalue { i });
        unsafe {
            let api = &**self.env;
            let bits =
                api.CallLongMethodA.unwrap()(self.env, self.receiver, self.passable, args.as_ptr());
            if api.ExceptionCheck.unwrap()(self.env) != 0 {
                Err(())
            } else {
                Ok(bits as u64)
            }
        }
    }

    fn sky_height(&self, x: i32, z: i32) -> Result<i32, ()> {
        let args = [jvalue { i: x }, jvalue { i: z }];
        unsafe {
            let api = &**self.env;
            let height =
                api.CallIntMethodA.unwrap()(self.env, self.receiver, self.sky, args.as_ptr());
            if api.ExceptionCheck.unwrap()(self.env) != 0 {
                Err(())
            } else {
                Ok(height)
            }
        }
    }
}

// Each world tile costs one callback, regardless of visits, diagonal checks, or floor samples.
// Allocate the costs and predecessors only for tiles actually touched during this search.
struct Tile {
    free: u64,
    cost: [f64; 64],
    parent_step: [u8; 64],
}

struct Grid {
    world: World,
    start: Pos,
    radius: i32,
    floor_gap: i32,
    floor_cost: f64,
    tile_min: Pos,
    size_x: usize,
    size_z: usize,
    tiles: Vec<Option<Box<Tile>>>,
    heights: Vec<i32>,
}

fn tile_cell([x, y, z]: Pos) -> usize {
    (((y & 3) << 4) | ((z & 3) << 2) | (x & 3)) as usize
}

impl Grid {
    fn new(
        world: World,
        start: Pos,
        radius: i32,
        floor_gap: i32,
        floor_cost: f64,
        to_sky: bool,
    ) -> Self {
        let [sx, sy, sz] = start;
        let tile_min = [
            (sx - radius) >> 2,
            (sy - radius - floor_gap) >> 2,
            (sz - radius) >> 2,
        ];
        let [nx, ny, nz] =
            std::array::from_fn(|i| (((start[i] + radius) >> 2) - tile_min[i] + 1) as usize);
        let count = nx * ny * nz;
        let heights = if to_sky {
            vec![i32::MIN; (radius as usize * 2 + 1).pow(2)]
        } else {
            Vec::new()
        };
        Self {
            world,
            start,
            radius,
            floor_gap,
            floor_cost,
            tile_min,
            size_x: nx,
            size_z: nz,
            tiles: (0..count).map(|_| None).collect(),
            heights,
        }
    }

    fn tile(&mut self, p: Pos) -> Result<&mut Tile, ()> {
        let [tx, ty, tz] = p.map(|v| v >> 2);
        let x = (tx - self.tile_min[0]) as usize;
        let y = (ty - self.tile_min[1]) as usize;
        let z = (tz - self.tile_min[2]) as usize;
        let slot = &mut self.tiles[(y * self.size_z + z) * self.size_x + x];
        if slot.is_none() {
            let free = self.world.tile([tx * 4, ty * 4, tz * 4])?;
            *slot = Some(Box::new(Tile {
                free,
                cost: [f64::INFINITY; 64],
                parent_step: [0; 64],
            }));
        }
        Ok(slot.as_deref_mut().unwrap())
    }

    fn free(&mut self, p: Pos) -> Result<bool, ()> {
        Ok((self.tile(p)?.free >> tile_cell(p)) & 1 != 0)
    }

    fn inside(&self, p: Pos) -> bool {
        (0..3).all(|i| p[i].abs_diff(self.start[i]) <= self.radius as u32)
    }

    fn height(&mut self, [x, _, z]: Pos) -> Result<i32, ()> {
        let width = self.radius as usize * 2 + 1;
        let col_x = (x - self.start[0] + self.radius) as usize;
        let col_z = (z - self.start[2] + self.radius) as usize;
        let slot = &mut self.heights[col_z * width + col_x];
        if *slot == i32::MIN {
            *slot = self.world.sky_height(x, z)?;
        }
        Ok(*slot)
    }

    fn heuristic(&mut self, p: Pos, target: Option<Pos>) -> Result<f64, ()> {
        if let Some(t) = target {
            let [dx, dy, dz] = std::array::from_fn(|i| f64::from(p[i]) - f64::from(t[i]));
            Ok((dx * dx + dy * dy + dz * dz).sqrt())
        } else {
            let height = self.height(p)?;
            Ok(if height == i32::MAX {
                0.0
            } else {
                f64::from((height - p[1]).max(0)) * 0.5
            })
        }
    }

    fn floor_penalty(&mut self, p: Pos, target: Option<Pos>) -> Result<f64, ()> {
        if Some(p) == target {
            return Ok(0.0);
        }
        let [x, y, z] = p;
        let mut gap = 0;
        while gap < self.floor_gap && self.free([x, y - gap - 1, z])? {
            gap += 1;
        }
        Ok(f64::from(self.floor_gap - gap) * self.floor_cost)
    }

    fn path(&mut self, mut p: Pos) -> Result<Vec<jlong>, ()> {
        let mut path = Vec::new();
        loop {
            let [x, y, z] = p.map(i64::from);
            path.push(((x & 0x3ff_ffff) << 38) | ((z & 0x3ff_ffff) << 12) | (y & 0xfff));
            if p == self.start {
                break;
            }
            let step = STEPS[self.tile(p)?.parent_step[tile_cell(p)] as usize];
            p = std::array::from_fn(|i| p[i] - step[i]);
        }
        path.reverse();
        Ok(path)
    }
}

#[derive(Clone, Copy)]
struct Node {
    p: Pos,
    f: f64,
    g: f64,
}

// Match java.util.PriorityQueue's choice of child on equal priorities. Equal-cost paths can
// be common in open rooms, and a different choice can change the exact smoothed flight path.
#[derive(Default)]
struct Open(Vec<Node>);

impl Open {
    fn push(&mut self, node: Node) {
        let mut i = self.0.len();
        self.0.push(node);
        while i > 0 {
            let parent = (i - 1) / 2;
            if node.f >= self.0[parent].f {
                break;
            }
            self.0[i] = self.0[parent];
            i = parent;
        }
        self.0[i] = node;
    }

    fn pop(&mut self) -> Option<Node> {
        let root = *self.0.first()?;
        let tail = self.0.pop().unwrap();
        if !self.0.is_empty() {
            let mut i = 0;
            while i < self.0.len() / 2 {
                let mut child = i * 2 + 1;
                if child + 1 < self.0.len() && self.0[child].f > self.0[child + 1].f {
                    child += 1;
                }
                if tail.f <= self.0[child].f {
                    break;
                }
                self.0[i] = self.0[child];
                i = child;
            }
            self.0[i] = tail;
        }
        Some(root)
    }
}

fn search(grid: &mut Grid, target: Option<Pos>, node_limit: i32) -> Result<Option<Vec<jlong>>, ()> {
    let start = grid.start;
    let mut open = Open::default();
    grid.tile(start)?.cost[tile_cell(start)] = 0.0;
    open.push(Node {
        p: start,
        g: 0.0,
        f: grid.heuristic(start, target)?,
    });
    let mut visited = 0;
    while visited < node_limit {
        let Some(Node { p, g, .. }) = open.pop() else {
            break;
        };
        if g > grid.tile(p)?.cost[tile_cell(p)] {
            continue;
        }
        visited += 1;
        let reached = match target {
            Some(t) => p == t,
            None => p[1] >= grid.height(p)?,
        };
        if reached {
            return grid.path(p).map(Some);
        }
        for (step, &[dx, dy, dz]) in STEPS.iter().enumerate() {
            let n = [p[0] + dx, p[1] + dy, p[2] + dz];
            if !grid.inside(n) || !grid.free(n)? {
                continue;
            }
            let diagonal = dx != 0 && dz != 0;
            if diagonal && (!grid.free([n[0], p[1], p[2]])? || !grid.free([p[0], p[1], n[2]])?) {
                continue;
            }
            let cost = g + if diagonal { 1.4142 } else { 1.0 };
            let cost = cost + grid.floor_penalty(n, target)?;
            let tile = grid.tile(n)?;
            let idx = tile_cell(n);
            if cost < tile.cost[idx] {
                tile.cost[idx] = cost;
                tile.parent_step[idx] = step as u8;
                open.push(Node {
                    p: n,
                    g: cost,
                    f: cost + grid.heuristic(n, target)?,
                });
            }
        }
    }
    Ok(None)
}

#[no_mangle]
pub unsafe extern "system" fn Java_io_github_genichimaruo_singulo_drone_NativeDroneSearch_find(
    env: *mut JNIEnv,
    receiver: jobject,
    sx: jint,
    sy: jint,
    sz: jint,
    tx: jint,
    ty: jint,
    tz: jint,
    to_sky: jboolean,
    radius: jint,
    node_limit: jint,
    floor_gap: jint,
    floor_cost: jdouble,
) -> jlongArray {
    let start = [sx, sy, sz];
    if env.is_null()
        || receiver.is_null()
        || !(1..=64).contains(&radius)
        || !(0..=8).contains(&floor_gap)
        || node_limit <= 0
        || start
            .iter()
            .any(|&v| v.abs_diff(0) > (i32::MAX - 100) as u32)
    {
        return ptr::null_mut();
    }
    let Some(world) = World::new(env, receiver) else {
        return ptr::null_mut();
    };
    let mut grid = Grid::new(world, start, radius, floor_gap, floor_cost, to_sky != 0);
    let target = (to_sky == 0).then_some([tx, ty, tz]);
    let Ok(Some(path)) = search(&mut grid, target, node_limit) else {
        return ptr::null_mut();
    };
    let api = &**env;
    let result = api.NewLongArray.unwrap()(env, path.len() as jint);
    if !result.is_null() {
        api.SetLongArrayRegion.unwrap()(env, result, 0, path.len() as jint, path.as_ptr());
    }
    result
}
