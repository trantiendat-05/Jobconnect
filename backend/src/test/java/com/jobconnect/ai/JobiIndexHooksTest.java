package com.jobconnect.ai;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.List;
import java.util.UUID;
import static org.mockito.Mockito.*;

class JobiIndexHooksTest {
    @Test void catalogInvalidationWaitsForCommit(){
        var index=mock(JobiIndexService.class);var knowledge=mock(JobiKnowledgeRepository.class);var router=mock(JobiFastIntentRouter.class);var hook=new JobiIndexHooks(index,knowledge);
        ReflectionTestUtils.setField(hook,"entityManager",mock(EntityManager.class));ReflectionTestUtils.setField(hook,"router",router);when(knowledge.skillJobIds(any())).thenReturn(List.of());
        TransactionSynchronizationManager.initSynchronization();
        try{hook.skill(UUID.randomUUID());verify(router,never()).invalidate();TransactionSynchronizationManager.getSynchronizations().forEach(s->s.afterCommit());verify(router,times(1)).invalidate();}finally{TransactionSynchronizationManager.clearSynchronization();}
    }
    @Test void rolledBackDomainChangeDoesNotInvalidateTheCommittedCatalog(){
        var index=mock(JobiIndexService.class);var knowledge=mock(JobiKnowledgeRepository.class);var router=mock(JobiFastIntentRouter.class);var hook=new JobiIndexHooks(index,knowledge);
        ReflectionTestUtils.setField(hook,"entityManager",mock(EntityManager.class));ReflectionTestUtils.setField(hook,"router",router);
        TransactionSynchronizationManager.initSynchronization();
        try{hook.job(UUID.randomUUID());TransactionSynchronizationManager.getSynchronizations().forEach(s->s.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK));verify(router,never()).invalidate();}finally{TransactionSynchronizationManager.clearSynchronization();}
    }
}
