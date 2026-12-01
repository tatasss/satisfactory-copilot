package com.satisfactorycopilot.claude;

import tools.jackson.databind.json.JsonMapper;

/** Le lecteur et l'écrivain JSON du module (Jackson 3, D-25), partagé et sans état. */
final class Json {

    static final JsonMapper MAPPER = JsonMapper.builder().build();

    private Json() {
    }
}
