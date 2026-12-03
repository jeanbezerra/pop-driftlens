package com.porto.ciops.coa.pop.driftlens.shared.controller;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;

@RestController
public class OpenApiController {

    @GetMapping(value = "/api/v1/openapi", produces = "application/json")
    public Resource specification() {
        return new ClassPathResource("openapi.json");
    }
}
