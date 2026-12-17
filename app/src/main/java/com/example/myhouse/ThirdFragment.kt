package com.example.myhouse

import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.example.myhouse.databinding.FragmentThirdBinding
import kotlinx.coroutines.launch

class ThirdFragment : Fragment() {

    private var _binding: FragmentThirdBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ThirdViewModel by viewModels()
    private var displayedBitmap: Bitmap? = null
    private var lastAppliedFullscreen: Boolean? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentThirdBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val cameraName = arguments?.getString("cameraName")
        binding.textviewCameraTitle.text = resolveCameraTitle(cameraName)

        setupClickListeners()
        observeViewModel()

        viewModel.init(cameraName)
    }

    private fun resolveCameraTitle(cameraName: String?): String {
        return when (cameraName?.lowercase()) {
            "front" -> getString(R.string.front)
            "front2" -> getString(R.string.front2)
            "east" -> getString(R.string.east)
            "west" -> getString(R.string.west)
            "enter" -> getString(R.string.enter)
            else -> getString(R.string.selected_camera)
        }
    }

    private fun setupClickListeners() {
        binding.buttonPrevFromThird.setOnClickListener {
            findNavController().popBackStack()
        }
        binding.buttonResetZoom.setOnClickListener {
            binding.imageView.resetZoom()
        }
        binding.buttonHideMenu.setOnClickListener {
            viewModel.setFullscreen(true)
        }
        binding.buttonShowMenu.setOnClickListener {
            viewModel.setFullscreen(false)
        }
        binding.left.setOnClickListener { viewModel.onLeftClicked() }
        binding.right.setOnClickListener { viewModel.onRightClicked() }
        binding.leftPush.setOnClickListener { viewModel.onLeftPushClicked() }
        binding.rightPush.setOnClickListener { viewModel.onRightPushClicked() }
        binding.reloadSelected.setOnClickListener { viewModel.onReloadSelectedClicked() }
        binding.leftMultiplied.setOnClickListener { viewModel.onLeftMultipliedClicked() }
        binding.rightMultiplied.setOnClickListener { viewModel.onRightMultipliedClicked() }
        binding.downloadReload.setOnClickListener { viewModel.onDownloadReloadClicked() }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    if (state.bitmap !== displayedBitmap) {
                        displayedBitmap = state.bitmap
                        binding.imageView.setImageBitmap(state.bitmap)
                    }

                    binding.progressbar.visibility = if (state.isLoading) View.VISIBLE else View.GONE
                    binding.imageView.visibility = if (state.isLoading) View.INVISIBLE else View.VISIBLE

                    state.statusText?.let { binding.textviewThird.text = it }
                    state.reloadButtonText?.let { binding.reloadSelected.text = it }
                    if (state.counterText != null) {
                        binding.textviewCounter.text = state.counterText
                        binding.textviewCounter.visibility = View.VISIBLE
                    } else {
                        binding.textviewCounter.visibility = View.GONE
                    }

                    setControlsEnabled(state.areControlsEnabled)

                    if (lastAppliedFullscreen != state.isFullscreen) {
                        lastAppliedFullscreen = state.isFullscreen
                        applyFullscreenMode(state.isFullscreen)
                    }
                }
            }
        }
    }

    private fun applyFullscreenMode(isFullscreen: Boolean) {
        val density = resources.displayMetrics.density
        val padH = if (isFullscreen) 0 else (12 * density).toInt()
        val padTop = if (isFullscreen) 0 else (12 * density).toInt()
        val padBottom = if (isFullscreen) 0 else (14 * density).toInt()
        binding.thirdRoot.setPadding(padH, padTop, padH, padBottom)

        binding.topBar.visibility = if (isFullscreen) View.GONE else View.VISIBLE
        binding.controlsDock.visibility = if (isFullscreen) View.GONE else View.VISIBLE
        binding.buttonShowMenu.visibility = if (isFullscreen) View.VISIBLE else View.GONE

        val cardParams = binding.photoCard.layoutParams as ConstraintLayout.LayoutParams
        val cardMarginV = if (isFullscreen) 0 else (12 * density).toInt()
        cardParams.topMargin = cardMarginV
        cardParams.bottomMargin = cardMarginV
        binding.photoCard.layoutParams = cardParams
        binding.photoCard.radius = if (isFullscreen) 0f else 20f * density
        binding.photoCard.strokeWidth = if (isFullscreen) 0 else (1 * density).toInt()
    }

    private fun setControlsEnabled(isEnabled: Boolean) {
        val alpha = if (isEnabled) 1.0f else 0.45f
        listOf(
            binding.left,
            binding.right,
            binding.leftPush,
            binding.rightPush,
            binding.reloadSelected,
            binding.leftMultiplied,
            binding.rightMultiplied,
            binding.downloadReload
        ).forEach { control ->
            control.isEnabled = isEnabled
            control.alpha = alpha
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        displayedBitmap = null
        lastAppliedFullscreen = null
        _binding = null
    }
}
