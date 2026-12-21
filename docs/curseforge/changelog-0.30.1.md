## Singulo 0.30.1

### Performance
- Reduced server load from the sunlight of Rayleigh scattering panels and artificial sky panels. Block changes now trigger a sunlight recalculation only when they touch the lit area, and sunlight lookups no longer wait on a lock shared with the lighting and rendering threads, even in worlds without panels.
- Sunlight brightness, day and night under the panels, and daylight detector output are unchanged.
- If the Overworld TPS is still lower with Singulo installed, please report it with a spark profile.
