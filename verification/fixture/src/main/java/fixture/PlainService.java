package fixture;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class PlainService {
    public void process() { save(); }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void save() { }
}
