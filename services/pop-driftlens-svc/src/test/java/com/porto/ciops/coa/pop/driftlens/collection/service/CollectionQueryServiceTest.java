package com.porto.ciops.coa.pop.driftlens.collection.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionFilter;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionReadRepository;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import org.junit.jupiter.api.Test;
import java.util.*;

class CollectionQueryServiceTest {
    private final CollectionReadRepository repository = mock(CollectionReadRepository.class);
    private final CollectionQueryService service = new CollectionQueryService(repository);
    private final UUID environment = UUID.randomUUID();
    private final AccessScope scope = new AccessScope(UUID.randomUUID(), List.of(environment), "reader");

    @Test
    void rejectsUnauthorizedEnvironmentsBeforeQueryingTheRepository() {
        var filter = new CollectionFilter(UUID.randomUUID(), null, null, null, null, null);
        assertThatThrownBy(() -> service.collections(scope, filter, null, 25)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsUnboundedSearchAndUnknownExecutionStates() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.collections(scope, new CollectionFilter(null,null,null,null,"a".repeat(121),null),null,25));
        assertThatIllegalArgumentException().isThrownBy(() -> service.collections(scope, new CollectionFilter(null,null,null,null,null,"INVALID"),null,25));
        verifyNoInteractions(repository);
    }

    @Test
    void preservesFalseFiltersAndCursorPagination() {
        var filter = new CollectionFilter(environment,"DYNATRACE",null,false,"prod","NEVER_RUN");
        UUID first = UUID.randomUUID(), next = UUID.randomUUID();
        when(repository.findCollections(scope, filter, null, 1)).thenReturn(List.of(Map.of("id",first),Map.of("id",next)));
        var page = service.collections(scope, filter, null, 1);
        assertThat(page.items()).hasSize(1);
        assertThat(page.nextCursor()).isEqualTo(first);
        verify(repository).findCollections(scope, filter, null, 1);
    }
}
