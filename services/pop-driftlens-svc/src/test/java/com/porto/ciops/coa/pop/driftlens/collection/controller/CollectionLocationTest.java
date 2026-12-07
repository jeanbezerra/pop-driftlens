package com.porto.ciops.coa.pop.driftlens.collection.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionQueryService;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionService;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.*;

class CollectionLocationTest {
    @Test
    void creationAndExecutionLocationsPreserveTheServletContext() throws Exception {
        var service = mock(CollectionService.class);
        var scopes = mock(CurrentAccessScope.class);
        UUID environment = UUID.randomUUID(), collection = UUID.randomUUID(), execution = UUID.randomUUID();
        when(scopes.current()).thenReturn(new AccessScope(UUID.randomUUID(), List.of(environment), "test"));
        when(service.save(any(), isNull(), any(), any(), any(), anyInt(), anyBoolean())).thenReturn(collection);
        when(service.enqueue(any(), eq(collection), eq("FULL_SYNC"), isNull())).thenReturn(execution);
        var mvc = MockMvcBuilders.standaloneSetup(new CollectionController(service,
                mock(CollectionQueryService.class), scopes)).build();
        mvc.perform(post("/pop-driftlens-svc/api/v1/collections").contextPath("/pop-driftlens-svc")
                .contentType("application/json").content("""
                        {"environmentId":"%s","domain":"HOST","config":{},"intervalSeconds":60,"enabled":true}
                        """.formatted(environment)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/pop-driftlens-svc/api/v1/collections/" + collection));
        mvc.perform(post("/pop-driftlens-svc/api/v1/collections/" + collection + "/sync")
                .contextPath("/pop-driftlens-svc"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "http://localhost/pop-driftlens-svc/api/v1/collections/executions/" + execution));
    }
}
