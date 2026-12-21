## Singulo 0.30.1

### Performance
- Reduced server load from the sunlight of Rayleigh scattering panels and artificial sky panels. Nearby block changes that cannot affect sunlight no longer trigger a recalculation, and sunlight lookups no longer wait on a lock shared with the lighting and rendering threads, even in worlds without panels.
- Sunlight brightness, day and night under the panels, and daylight detector output are unchanged.
- If the Overworld TPS is still lower with Singulo installed, please report it with a spark profile.

### Compatibility

- Applied Singulo 0.2.7 requires Singulo 0.30.0 and will not load with 0.30.1.
