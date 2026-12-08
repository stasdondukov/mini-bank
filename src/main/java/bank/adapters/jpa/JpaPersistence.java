package bank.adapters.jpa;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

import javax.sql.DataSource;
import java.util.Map;

public final class JpaPersistence {
    private JpaPersistence() {
    }

    public static EntityManagerFactory open(DataSource dataSource) {
        return Persistence.createEntityManagerFactory("mini-bank",
            Map.of("jakarta.persistence.nonJtaDataSource", dataSource));
    }
}
