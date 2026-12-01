package com.salazarignacio.pos.service;

import java.util.List;

public interface GenericService<T> {

    void save(T entity) throws Exception;

    T findById(int id) throws Exception;

    List<T> findByCode(String id) throws Exception;

    List<T> findAll() throws Exception;

    void update(int id, T entity) throws Exception;

    void delete(int id) throws Exception;
}
