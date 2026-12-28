package com.muaraai.sonora.playback

import com.muaraai.sonora.domain.model.Track

enum class RepeatMode { OFF, ALL, ONE }

class QueueManager {
    private val _items = mutableListOf<Track>()
    val items: List<Track> get() = _items.toList()

    private val _repeatTargets = mutableListOf<Int>()
    var currentPlayIteration: Int = 1
        private set

    val currentRepeatTarget: Int
        get() = _repeatTargets.getOrNull(currentIndex) ?: 1

    private val _shuffleOrder = mutableListOf<Int>()
    private var shufflePosition: Int = -1

    var currentIndex: Int = -1
        private set

    var shuffleEnabled: Boolean = false
        private set

    var repeatMode: RepeatMode = RepeatMode.OFF
        private set

    val currentTrack: Track?
        get() = _items.getOrNull(currentIndex)

    fun setQueue(tracks: List<Track>, startIndex: Int = 0, repeatCounts: List<Int> = emptyList()) {
        _items.clear()
        _items.addAll(tracks)
        _repeatTargets.clear()
        for (i in tracks.indices) {
            _repeatTargets.add(repeatCounts.getOrElse(i) { 1 }.coerceIn(1, 20))
        }
        currentPlayIteration = 1
        currentIndex = if (_items.isEmpty()) -1 else startIndex.coerceIn(0, _items.lastIndex)
        rebuildShuffleOrder()
    }

    fun setTrackRepeatCount(index: Int, count: Int) {
        if (index !in _repeatTargets.indices) return
        val clamped = count.coerceIn(1, 20)
        _repeatTargets[index] = clamped
        if (index == currentIndex && currentPlayIteration > clamped) {
            currentPlayIteration = clamped
        }
    }

    fun targetRepeatAt(index: Int): Int = _repeatTargets.getOrNull(index) ?: 1

    fun playNext(track: Track) {
        if (_items.isEmpty()) {
            _items.add(track)
            _repeatTargets.add(1)
            currentIndex = 0
            currentPlayIteration = 1
            rebuildShuffleOrder()
            return
        }
        val insertAt = (currentIndex + 1).coerceIn(0, _items.size)
        _items.add(insertAt, track)
        _repeatTargets.add(insertAt, 1)
        rebuildShuffleOrder()
    }

    fun addToEnd(track: Track) {
        _items.add(track)
        _repeatTargets.add(1)
        if (currentIndex == -1) {
            currentIndex = 0
            currentPlayIteration = 1
        }
        rebuildShuffleOrder()
    }

    fun removeAt(index: Int) {
        if (index !in _items.indices) return
        val removingCurrent = index == currentIndex
        _items.removeAt(index)
        _repeatTargets.removeAt(index)
        currentIndex = when {
            _items.isEmpty() -> -1
            index < currentIndex -> currentIndex - 1
            index == currentIndex -> currentIndex.coerceAtMost(_items.lastIndex)
            else -> currentIndex
        }
        if (removingCurrent || _items.isEmpty()) {
            currentPlayIteration = 1
        }
        rebuildShuffleOrder()
    }

    fun move(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in _items.indices || toIndex !in _items.indices || fromIndex == toIndex) return
        val moved = _items.removeAt(fromIndex)
        val movedRepeat = _repeatTargets.removeAt(fromIndex)
        _items.add(toIndex, moved)
        _repeatTargets.add(toIndex, movedRepeat)
        currentIndex = when (currentIndex) {
            fromIndex -> toIndex
            in (fromIndex + 1)..toIndex -> currentIndex - 1
            in toIndex until fromIndex -> currentIndex + 1
            else -> currentIndex
        }
        rebuildShuffleOrder()
    }

    fun clear() {
        _items.clear()
        _repeatTargets.clear()
        _shuffleOrder.clear()
        shufflePosition = -1
        currentIndex = -1
        currentPlayIteration = 1
    }

    fun skipToIndex(index: Int): Track? {
        if (index !in _items.indices) return null
        currentIndex = index
        currentPlayIteration = 1
        rebuildShuffleOrder()
        return _items[currentIndex]
    }

    fun insertAt(index: Int, track: Track, repeatCount: Int = 1) {
        val target = index.coerceIn(0, _items.size)
        _items.add(target, track)
        _repeatTargets.add(target, repeatCount.coerceIn(1, 20))
        when {
            currentIndex == -1 -> currentIndex = 0
            target <= currentIndex -> currentIndex += 1
        }
        if (shuffleEnabled && _shuffleOrder.isNotEmpty()) {
            val shifted = _shuffleOrder.map { if (it >= target) it + 1 else it }.toMutableList()
            shifted.add((shufflePosition + 1).coerceIn(0, shifted.size), target)
            _shuffleOrder.clear()
            _shuffleOrder.addAll(shifted)
        }
    }

    fun peekNext(): Track? {
        if (_items.isEmpty()) return null
        if (shuffleEnabled && _shuffleOrder.isNotEmpty()) {
            if (shufflePosition + 1 < _shuffleOrder.size) {
                return _items.getOrNull(_shuffleOrder[shufflePosition + 1])
            }
            return if (repeatMode == RepeatMode.ALL) _items.getOrNull(_shuffleOrder[0]) else null
        }
        val nextIdx = currentIndex + 1
        if (nextIdx in _items.indices) return _items[nextIdx]
        return if (repeatMode == RepeatMode.ALL) _items.firstOrNull() else null
    }

    fun next(autoAdvance: Boolean = false): Track? {
        if (_items.isEmpty()) return null
        if (autoAdvance && repeatMode == RepeatMode.ONE) return currentTrack
        if (autoAdvance && currentPlayIteration < currentRepeatTarget) {
            currentPlayIteration += 1
            return currentTrack
        }
        currentPlayIteration = 1

        if (shuffleEnabled && _shuffleOrder.isNotEmpty()) {
            if (shufflePosition + 1 < _shuffleOrder.size) {
                shufflePosition += 1
                currentIndex = _shuffleOrder[shufflePosition]
                return _items[currentIndex]
            }
            return if (repeatMode == RepeatMode.ALL) {
                shufflePosition = 0
                currentIndex = _shuffleOrder[0]
                _items[currentIndex]
            } else {
                null
            }
        }

        if (currentIndex + 1 < _items.size) {
            currentIndex += 1
            return _items[currentIndex]
        }
        return if (repeatMode == RepeatMode.ALL) {
            currentIndex = 0
            _items[0]
        } else {
            null
        }
    }

    fun previous(): Track? {
        if (_items.isEmpty()) return null
        currentPlayIteration = 1

        if (shuffleEnabled && _shuffleOrder.isNotEmpty()) {
            if (shufflePosition - 1 >= 0) {
                shufflePosition -= 1
                currentIndex = _shuffleOrder[shufflePosition]
                return _items[currentIndex]
            }
            return if (repeatMode == RepeatMode.ALL) {
                shufflePosition = _shuffleOrder.lastIndex
                currentIndex = _shuffleOrder[shufflePosition]
                _items[currentIndex]
            } else {
                null
            }
        }

        if (currentIndex - 1 >= 0) {
            currentIndex -= 1
            return _items[currentIndex]
        }
        return if (repeatMode == RepeatMode.ALL) {
            currentIndex = _items.lastIndex
            _items[currentIndex]
        } else {
            null
        }
    }

    fun toggleShuffle() {
        shuffleEnabled = !shuffleEnabled
        rebuildShuffleOrder()
    }

    fun cycleRepeatMode() {
        repeatMode = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
    }

    private fun rebuildShuffleOrder() {
        _shuffleOrder.clear()
        if (!shuffleEnabled || _items.isEmpty() || currentIndex !in _items.indices) {
            shufflePosition = -1
            return
        }
        val others = _items.indices.filter { it != currentIndex }.shuffled()
        _shuffleOrder.add(currentIndex)
        _shuffleOrder.addAll(others)
        shufflePosition = 0
    }
}
