package fixture;

import static org.springframework.transaction.annotation.Propagation.REQUIRES_NEW;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {
    public void process() {
        save(1); // expect SpringRequiresNewSelfInvocation
        this.save(2); // expect SpringRequiresNewSelfInvocation
        saveQualified(); // expect SpringRequiresNewSelfInvocation
        save("ordinary overload");
        new PaymentService().save(3);
        Runnable task = new Runnable() {
            public void run() { save(4); }
        };
        task.run();
        Runnable lambda = () -> new PaymentService().save(6);
        lambda.run();
        unrelated();
        @Service
        class LocalService {
            void process() { localSave(); }
            @Transactional(propagation = REQUIRES_NEW)
            public void localSave() { }
        }
        new LocalService().process();
    }

    @Transactional(propagation = REQUIRES_NEW)
    public void save(int value) { }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void saveQualified() { }

    public void save(String value) { }

    @Other.Transactional
    public void unrelated() { }

    static class Other {
        @interface Transactional { }
    }

    @Service
    class Nested {
        void run() { PaymentService.this.save(5); nestedSave(); }
        @Transactional(propagation = REQUIRES_NEW)
        public void nestedSave() { }
    }
}

@Service
abstract class AbstractService {
    void process() { save(); }
    @Transactional(propagation = REQUIRES_NEW)
    public void save() { }
}

@Service
interface InterfaceService {
    default void process() { save(); }
    @Transactional(propagation = REQUIRES_NEW)
    default void save() { }
}
