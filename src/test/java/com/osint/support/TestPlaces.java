package com.osint.support;

import com.osint.db.repository.PlaceRepository;
import com.osint.service.PlaceService;
import java.lang.reflect.Proxy;
import java.util.List;

public final class TestPlaces {
    private TestPlaces() { }

    public static PlaceService empty() {
        var repository = (PlaceRepository) Proxy.newProxyInstance(TestPlaces.class.getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                    if (!List.of("searchByNameOrAliases", "findAllById").contains(method.getName())) {
                        throw new AssertionError("Unexpected place repository call: " + method.getName());
                    }
                    return List.of();
                });
        return com.osint.support.PlaceServices.withRepository(repository);
    }
}
