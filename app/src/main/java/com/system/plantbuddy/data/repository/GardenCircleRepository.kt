package com.system.plantbuddy.data.repository

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.CircleFeedData
import com.system.plantbuddy.data.model.GardenCircle

interface GardenCircleRepository {
    suspend fun getMyCircles(): List<GardenCircle>
    suspend fun createCircle(
        name: String,
        displayName: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): GardenCircle

    suspend fun joinCircleByCode(
        inviteCode: String,
        displayName: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): GardenCircle

    suspend fun renameCircle(circleId: String, newName: String): GardenCircle
    suspend fun leaveCircle(circleId: String)
    suspend fun deleteCircle(circleId: String)
    suspend fun getCircleFeed(
        circleId: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): CircleFeedData?

    suspend fun setMySharedPlants(
        circleId: String,
        plantIds: Set<String>,
        nowMillis: Long = System.currentTimeMillis(),
    )
}

class MockGardenCircleRepository : GardenCircleRepository {
    override suspend fun getMyCircles(): List<GardenCircle> = DatabaseMock.getMyCircles()

    override suspend fun createCircle(
        name: String,
        displayName: String,
        nowMillis: Long,
    ): GardenCircle = DatabaseMock.createCircle(name = name, displayName = displayName, nowMillis = nowMillis)

    override suspend fun joinCircleByCode(
        inviteCode: String,
        displayName: String,
        nowMillis: Long,
    ): GardenCircle = DatabaseMock.joinCircleByCode(
        inviteCode = inviteCode,
        displayName = displayName,
        nowMillis = nowMillis,
    )

    override suspend fun renameCircle(circleId: String, newName: String): GardenCircle =
        DatabaseMock.renameCircle(circleId = circleId, newName = newName)

    override suspend fun leaveCircle(circleId: String) {
        DatabaseMock.leaveCircle(circleId)
    }

    override suspend fun deleteCircle(circleId: String) {
        DatabaseMock.deleteCircle(circleId)
    }

    override suspend fun getCircleFeed(circleId: String, nowMillis: Long): CircleFeedData? =
        DatabaseMock.getCircleFeed(circleId = circleId, nowMillis = nowMillis)

    override suspend fun setMySharedPlants(
        circleId: String,
        plantIds: Set<String>,
        nowMillis: Long,
    ) {
        DatabaseMock.setSharedPlants(circleId = circleId, plantIds = plantIds, nowMillis = nowMillis)
    }
}
