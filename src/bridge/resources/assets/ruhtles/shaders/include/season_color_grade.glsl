vec3 gradeScene(vec3 scene) {
    vec3 multiplier = seasonColor(vec3(1.0, 1.04, 1.0), vec3(1.075, 1.045, 0.95),
        vec3(1.12, 1.02, 0.88), vec3(0.94, 1.015, 1.07), vec3(1.0));
    float saturation = mix(seasonal(1.1, 1.17, 1.13, 0.88, 1.0), 0.68, storm);
    vec3 adjusted = mix(vec3(luma(scene)), scene, saturation) * multiplier * wf(114) * (1.0 - storm * 0.23);
    return mix(scene, adjusted, mix(0.26, 0.95, wf(120)));
}
