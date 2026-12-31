package com.jobconnect.ai;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.util.UUID;

/** Called inside the existing domain transaction; only durable queue writes, never network I/O. */
@Component
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiIndexHooks {
    @org.springframework.beans.factory.annotation.Autowired(required=false) private JobiFastIntentRouter router;
    @PersistenceContext private EntityManager entityManager;
    private final JobiIndexService index;private final JobiKnowledgeRepository knowledge;
    public JobiIndexHooks(JobiIndexService index,JobiKnowledgeRepository knowledge){this.index=index;this.knowledge=knowledge;}
    public void job(UUID id){entityManager.flush();index.enqueue(id);invalidateCatalogAfterCommit();}
    public void company(UUID id){entityManager.flush();knowledge.companyJobIds(id).forEach(index::enqueue);}
    public void category(UUID id){entityManager.flush();knowledge.categoryJobIds(id).forEach(index::enqueue);invalidateCatalogAfterCommit();}
    public void skill(UUID id){entityManager.flush();knowledge.skillJobIds(id).forEach(index::enqueue);invalidateCatalogAfterCommit();}
    private void invalidateCatalogAfterCommit(){
        if(router==null)return;
        if(org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive())
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization(){@Override public void afterCommit(){router.invalidate();}});
        else router.invalidate();
    }
}
