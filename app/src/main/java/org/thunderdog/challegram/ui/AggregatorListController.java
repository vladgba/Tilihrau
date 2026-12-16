package org.thunderdog.challegram.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.BackHeaderButton;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.unsorted.Settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import me.vkryl.android.widget.FrameLayoutFix;

public class AggregatorListController extends ViewController<Void> {
  private RecyclerView recyclerView;
  private FolderAdapter adapter;
  private final List<Settings.AggregatorFolder> folders = new ArrayList<>();

  public AggregatorListController (@NonNull Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public int getId () {
    return R.id.btn_channelAggregator;
  }

  @Override
  public CharSequence getName () {
    return Lang.getString(R.string.Aggregators);
  }

  @Override
  protected int getBackButton () {
    return BackHeaderButton.TYPE_BACK;
  }

  @Override
  protected View onCreateView (Context context) {
    LinearLayout root = new LinearLayout(context);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(Theme.backgroundColor());
    addThemeBackgroundColorListener(root, ColorId.background);

    recyclerView = new RecyclerView(context);
    recyclerView.setLayoutManager(new LinearLayoutManager(context));
    adapter = new FolderAdapter();
    recyclerView.setAdapter(adapter);
    recyclerView.setPadding(0, Screen.dp(6f), 0, Screen.dp(6f));
    recyclerView.setClipToPadding(false);
    root.addView(recyclerView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    TextView createBtn = new TextView(context);
    createBtn.setGravity(Gravity.CENTER);
    createBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    createBtn.setTypeface(Fonts.getRobotoMedium());
    createBtn.setTextColor(Theme.getColor(ColorId.fillingPositiveContent));
    createBtn.setText("+ " + Lang.getString(R.string.CreateAggregator));
    GradientDrawable btnBg = new GradientDrawable();
    btnBg.setColor(Theme.getColor(ColorId.fillingPositive));
    btnBg.setCornerRadius(Screen.dp(10f));
    createBtn.setBackground(btnBg);
    createBtn.setPadding(Screen.dp(16f), Screen.dp(12f), Screen.dp(16f), Screen.dp(12f));
    createBtn.setOnClickListener(v ->
      ChannelAggregatorController.showCreateAggregatorDialog(context(), tdlib, created -> reload())
    );
    LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    btnLp.setMargins(Screen.dp(14f), Screen.dp(8f), Screen.dp(14f), Screen.dp(14f));
    root.addView(createBtn, btnLp);

    reload();
    return root;
  }

  @Override
  public void onFocus () {
    super.onFocus();
    reload();
  }

  private void reload () {
    folders.clear();
    folders.addAll(Settings.instance().getAggregators(tdlib.id()));
    if (adapter != null) {
      adapter.notifyDataSetChanged();
    }
  }

  private void showFolderActions (Settings.AggregatorFolder folder) {
    CharSequence[] options = new CharSequence[] {
      Lang.getString(R.string.RenameAggregator),
      Lang.getString(R.string.DeleteAggregator)
    };
    new AlertDialog.Builder(context(), Theme.dialogTheme())
      .setTitle(folder.name)
      .setItems(options, (dialog, which) -> {
        if (which == 0) {
          showRenameDialog(folder);
        } else if (which == 1) {
          Settings.instance().deleteAggregator(tdlib.id(), folder.id);
          reload();
        }
      })
      .show();
  }

  private void showRenameDialog (Settings.AggregatorFolder folder) {
    EditText input = new EditText(context());
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    input.setText(folder.name);
    input.setSelection(folder.name.length());
    int pad = Screen.dp(16f);
    FrameLayoutFix container = new FrameLayoutFix(context());
    container.setPadding(pad, Screen.dp(8f), pad, 0);
    container.addView(input, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    new AlertDialog.Builder(context(), Theme.dialogTheme())
      .setTitle(R.string.RenameAggregator)
      .setView(container)
      .setPositiveButton(R.string.OK, (d, w) -> {
        String name = input.getText().toString().trim();
        if (!TextUtils.isEmpty(name)) {
          Settings.instance().renameAggregator(tdlib.id(), folder.id, name);
          reload();
        }
      })
      .setNegativeButton(R.string.Cancel, null)
      .show();
  }

  private class FolderAdapter extends RecyclerView.Adapter<FolderHolder> {
    @NonNull
    @Override
    public FolderHolder onCreateViewHolder (@NonNull ViewGroup parent, int viewType) {
      LinearLayout card = new LinearLayout(parent.getContext());
      card.setOrientation(LinearLayout.VERTICAL);
      card.setPadding(Screen.dp(16f), Screen.dp(12f), Screen.dp(16f), Screen.dp(12f));

      GradientDrawable bg = new GradientDrawable();
      bg.setColor(Theme.fillingColor());
      bg.setCornerRadius(Screen.dp(12f));
      card.setBackground(bg);

      RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      );
      lp.setMargins(Screen.dp(12f), Screen.dp(4f), Screen.dp(12f), Screen.dp(4f));
      card.setLayoutParams(lp);

      TextView titleView = new TextView(parent.getContext());
      titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
      titleView.setTypeface(Fonts.getRobotoMedium());
      titleView.setTextColor(Theme.getColor(ColorId.text));
      card.addView(titleView);

      TextView countView = new TextView(parent.getContext());
      countView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
      countView.setTypeface(Fonts.getRobotoRegular());
      countView.setTextColor(Theme.textDecentColor());
      countView.setPadding(0, Screen.dp(2f), 0, 0);
      card.addView(countView);

      return new FolderHolder(card, titleView, countView);
    }

    @Override
    public void onBindViewHolder (@NonNull FolderHolder holder, int position) {
      Settings.AggregatorFolder folder = folders.get(position);
      holder.titleView.setText(folder.name);
      holder.countView.setText(Lang.getString(R.string.AggregatorChannelsCount, String.valueOf(folder.chatIds.size())));
      holder.itemView.setOnClickListener(v -> {
        if (folder.chatIds.isEmpty()) {
          UI.showToast(R.string.AggregatorEmptyHint, Toast.LENGTH_SHORT);
          return;
        }
        TdApi.Chat firstChat = null;
        for (Long chId : folder.chatIds) {
          firstChat = tdlib.chatSync(chId);
          if (firstChat != null) {
            break;
          }
        }
        if (firstChat == null) {
          UI.showToast(R.string.AggregatorEmptyHint, Toast.LENGTH_SHORT);
          return;
        }
        MessagesController c = new MessagesController(context(), tdlib);
        c.setArguments(new MessagesController.Arguments(null, firstChat, null, null, null, org.thunderdog.challegram.component.chat.MessagesManager.HIGHLIGHT_MODE_NONE, null).setAggregatorId(folder.id));
        navigateTo(c);
      });
      holder.itemView.setOnLongClickListener(v -> {
        showFolderActions(folder);
        return true;
      });
    }

    @Override
    public int getItemCount () {
      return folders.size();
    }
  }

  private static class FolderHolder extends RecyclerView.ViewHolder {
    final TextView titleView;
    final TextView countView;

    FolderHolder (View itemView, TextView titleView, TextView countView) {
      super(itemView);
      this.titleView = titleView;
      this.countView = countView;
    }
  }
}
