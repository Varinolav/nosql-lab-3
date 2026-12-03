package ru.nosql.lab3.repository.mongo;

import org.springframework.data.mongodb.repository.MongoRepository;
import ru.nosql.lab3.domain.mongo.Room;

import java.util.List;

public interface MongoRoomRepository extends MongoRepository<Room, String> {
    List<Room> findAllByActiveTrueOrderByBuildingAscNumberAsc();
}
