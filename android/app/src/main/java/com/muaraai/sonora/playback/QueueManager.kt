package com.muaraai.sonora.playback

import com.muaraai.sonora.domain.model.Track

enum class RepeatMode { OFF, ALL, ONE }

class QueueManager {
    private val _items = mutableListOf<Track>()
    val items: List<Track> get() = _items.toList()

    var currentIndex: Int = -1
        private set

    var shuffleEnabled: Boolean = false
        private set

    var repeatMode: RepeatMode = RepeatMode.OFF
        private set

    val currentTrack: Track?
        get() = _items.getOrNull(currentIndex)

    fun setQueue(tracks: List<Track>, startIndex: Int = 0) {
        _items.clear()
        _items.addAll(tracks)
        currentIndex = if (_items.isEmpty()) -1 else startIndex.coerceIn(0, _items.lastIndex)
    }

    fun playNext(track: Track) {
        if (_items.isEmpty()) {
            _items.add(track)
            currentIndex = 0
            return
        }
        val insertAt = (currentIndex + 1).coerceIn(0, _items.size)
        _items.add(insertAt, track)
    }

    fun addToEnd(track: Track) {
        _items.add(track)
        if (currentIndex == -1) {
            currentIndex = 0
        }
    }

    fun removeAt(index: Int) {
        if (index !in _items.indices) return
        _items.removeAt(index)
        currentIndex = when {
            _items.isEmpty() -> -1
            index < currentIndex -> currentIndex - 1
            index == currentIndex -> currentIndex.coerceAtMost(_items.lastIndex)
            else -> currentIndex
        }
    }

    fun move(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in _items.indices || toIndex !in _items.indices || fromIndex == toIndex) return
        val moved = _items.removeAt(fromIndex)
        _items.add(toIndex, moved)
        currentIndex = when (currentIndex) {
            fromIndex -> toIndex
            in (fromIndex + 1)..toIndex -> currentIndex - 1
            in toIndex until fromIndex -> currentIndex + 1
            else -> currentIndex
        }
    }

    fun clear() {
        _items.clear()
        currentIndex = -1
    }

    fun selectIndex(index: Int): Track? {
        if (index !in _items.indices) return null
        currentIndex = index
        return _items[currentIndex]
    }

    fun next(): Track? {
        if (_items.isEmpty()) return null
        if (repeatMode == RepeatMode.ONE) return currentTrack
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
        if (currentIndex - 1 >= 0) {
            currentIndex -= 1
            return _items[currentIndex]
        }
        return if (repeatMode == RepeatMode.ALL) {
            currentIndex = _items.lastIndex
            _items[currentIndex]
        } else {
            _items[0]
        }
    }

    fun toggleShuffle() {
        shuffleEnabled = !shuffleEnabled
    }

    fun cycleRepeatMode() {
        repeatMode = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
    }
}
