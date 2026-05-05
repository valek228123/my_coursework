package by.bsuir.contracts.server.bootstrap;

import by.bsuir.contracts.common.ContractStatus;
import by.bsuir.contracts.common.Role;
import by.bsuir.contracts.server.domain.AppUser;
import by.bsuir.contracts.server.domain.Contract;
import by.bsuir.contracts.server.security.PasswordHasher;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;

import java.time.LocalDate;

public final class DatabaseSeeder {

    private DatabaseSeeder() {
    }

    public static void seedIfEmpty(SessionFactory sf) {
        try (Session s = sf.openSession()) {
            Transaction tx = s.beginTransaction();
            normalizeLegacyRoles(s);
            Long count = s.createQuery("select count(*) from AppUser", Long.class).getSingleResult();
            if (count != null && count > 0) {
                tx.commit();
                return;
            }
            createUser(s, "admin", "admin123", Role.ADMIN, "admin@local");
            createUser(s, "manager", "manager123", Role.MANAGER, "manager@local");

            AppUser manager = s.createQuery("from AppUser u where u.username = 'manager'", AppUser.class)
                    .getSingleResult();
            Contract c1 = new Contract();
            c1.setNumber("DOG-2026-001");
            c1.setTitle("Договор на сопровождение ПО");
            c1.setEndDate(LocalDate.now().plusDays(2));
            c1.setStatus(ContractStatus.ACTIVE);
            c1.setCreatedBy(manager);
            s.persist(c1);

            Contract c2 = new Contract();
            c2.setNumber("DOG-2026-002");
            c2.setTitle("Договор поставки оборудования");
            c2.setEndDate(LocalDate.now().minusDays(1));
            c2.setStatus(ContractStatus.ACTIVE);
            c2.setCreatedBy(manager);
            s.persist(c2);

            tx.commit();
        }
    }

    private static void normalizeLegacyRoles(Session s) {
        s.createNativeMutationQuery(
                "update app_users set role = 'MANAGER' where role not in ('ADMIN', 'MANAGER')"
        ).executeUpdate();
    }

    private static void createUser(Session s, String name, String pass, Role role, String email) {
        AppUser u = new AppUser();
        u.setUsername(name);
        u.setPasswordHash(PasswordHasher.hash(pass));
        u.setRole(role);
        u.setEmail(email);
        s.persist(u);
    }
}
