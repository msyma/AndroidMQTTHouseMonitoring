package com.example.myhouse

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.myhouse.databinding.FragmentFirstBinding
import kotlinx.coroutines.launch

class FirstFragment : Fragment() {

    private var _binding: FragmentFirstBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFirstBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.buttonConnect.setOnClickListener {
            connectToMqtt()
        }
    }

    private fun connectToMqtt() {
        val ipMqtt = binding.ipEditText.text.toString().trim()
        val username = binding.usernameEditText.text.toString().trim()
        val password = binding.passwordEditText.text.toString()

        if (ipMqtt.isBlank() || username.isBlank() || password.isBlank()) {
            Toast.makeText(
                requireContext(),
                getString(R.string.fill_all_fields),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        setConnectingUi(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val result = MqttClientManager.connect(
                context = requireContext(),
                brokerUrl = ipMqtt,
                mqttUser = username,
                mqttPassword = password
            )

            if (_binding == null) return@launch

            result.onSuccess {
                MqttClientManager.subscribe(Constants.MQTT_TOPIC_STD)
                MqttClientManager.subscribe(Constants.MQTT_TOPIC_CAM)
                // NOTE (Security): Internal server requests have been redacted for security reasons
                // — implementation is not available in the public repository.
                MqttClientManager.requestMediaList()
                MqttClientManager.requestDiskUsage()

                Toast.makeText(
                    requireContext(),
                    getString(R.string.connection_success),
                    Toast.LENGTH_SHORT
                ).show()
                setConnectingUi(false)
                findNavController().navigate(R.id.action_FirstFragment_to_SecondFragment)
            }.onFailure { error ->
                setConnectingUi(false)
                Toast.makeText(
                    requireContext(),
                    getString(R.string.connection_error, error.message ?: "unknown error"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun setConnectingUi(isConnecting: Boolean) {
        binding.buttonConnect.isEnabled = !isConnecting
        binding.buttonConnect.text = getString(
            if (isConnecting) R.string.connecting else R.string.connect
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
