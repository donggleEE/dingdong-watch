package com.example.myapplication.sensor

class FetalMovementDetector {
    private var eventInProgress = false
    private var eventStartAtMillis = 0L
    private var eventPeak = 0
    private var eventDetectedWhileMoving = false

    fun process(frame: SensorFrame): MovementEvent? {
        val aboveThreshold = frame.maxPiezo >= PRESS_THRESHOLD

        if (!eventInProgress && aboveThreshold) {
            eventInProgress = true
            eventStartAtMillis = frame.measuredAtMillis
            eventPeak = frame.maxPiezo
            eventDetectedWhileMoving = frame.isUserMoving
            return null
        }

        if (eventInProgress && aboveThreshold) {
            eventPeak = maxOf(eventPeak, frame.maxPiezo)
            eventDetectedWhileMoving = eventDetectedWhileMoving || frame.isUserMoving
            return null
        }

        if (eventInProgress && !aboveThreshold) {
            eventInProgress = false
            return MovementEvent(
                measuredAtMillis = eventStartAtMillis,
                strength = MovementStrength.fromPiezo(eventPeak),
                maxPiezo = eventPeak,
                detectedWhileMoving = eventDetectedWhileMoving,
            )
        }

        return null
    }

    companion object {
        const val SENSOR_COUNT = 16
        const val PRESS_THRESHOLD = 3500
        const val RESTING_START_THRESHOLD = PRESS_THRESHOLD
        const val MOVING_START_THRESHOLD = 4090
    }
}
