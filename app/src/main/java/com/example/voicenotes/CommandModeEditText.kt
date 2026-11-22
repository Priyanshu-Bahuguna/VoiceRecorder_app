package com.example.voicenotes

import android.content.Context
import android.util.AttributeSet
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.appcompat.widget.AppCompatEditText

class CommandModeEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    init {
        // Suppress the soft keyboard entirely from popping up when this view gains focus
        showSoftInputOnFocus = false
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        // Calling super configures outAttrs properly (important for screen readers)
        super.onCreateInputConnection(outAttrs)
        
        // Tell the system this field accepts NO text variations from input devices
        outAttrs.inputType = EditorInfo.TYPE_NULL
        
        // Returning null guarantees that no text engine can ever call commitText() 
        return null
    }
}