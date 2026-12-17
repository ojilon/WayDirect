package com.waydirect.ui;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.waydirect.R;
import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.PathCache;
import com.waydirect.bridge.PathRegistry;
import com.waydirect.bridge.RouteLogger;
import com.waydirect.core.Config;
import com.waydirect.core.GlassBlur;
import com.waydirect.core.ThemePrefs;
import com.waydirect.core.UiChrome;

//fragment_transfer.xml becomes FragmentTransferBinding
import com.waydirect.databinding.FragmentTransferBinding;

import com.waydirect.network.NetworkCallback;
import com.waydirect.network.NetworkManager;
import com.waydirect.storage.FileIndexer;
import com.waydirect.transfer.RecentTransfersStore;
import com.waydirect.transfer.TransferController;
import com.waydirect.transfer.TransferQueue;
import com.waydirect.utils.FormatSizes;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
