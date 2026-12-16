package org.thunderdog.challegram.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.util.Linkify;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.BackHeaderButton;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.MessageListener;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.unsorted.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import me.vkryl.android.widget.FrameLayoutFix;
import tgx.td.MessageId;
import tgx.td.Td;

public class ChannelAggregatorController extends ViewController<String> implements MessageListener {
  private static final int INITIAL_PER_CHANNEL_LIMIT = 25;
  private static final int OLDER_PER_CHANNEL_LIMIT = 20;

  public static void showAggregatorPicker (@NonNull ViewController<?> context, @NonNull Tdlib tdlib, @NonNull List<Long> chatIds, @Nullable Runnable onDone) {
    if (chatIds.isEmpty()) {
      return;
    }
    List<Settings.AggregatorFolder> folders = Settings.instance().getAggregators(tdlib.id());
    CharSequence[] names = new CharSequence[folders.size()];
    boolean[] checked = new boolean[folders.size()];
    for (int i = 0; i < folders.size(); i++) {
      Settings.AggregatorFolder folder = folders.get(i);
      names[i] = folder.name;
      boolean allIn = true;
      for (Long chatId : chatIds) {
        if (!folder.chatIds.contains(chatId)) {
          allIn = false;
          break;
        }
      }
      checked[i] = allIn;
    }
    AlertDialog.Builder builder = new AlertDialog.Builder(context.context(), Theme.dialogTheme());
    builder.setTitle(R.string.ChannelAggregator);
    builder.setMultiChoiceItems(names, checked, (dialog, which, isChecked) -> checked[which] = isChecked);
    builder.setPositiveButton(R.string.OK, (dialog, which) -> {
      for (int i = 0; i < folders.size(); i++) {
        String aggId = folders.get(i).id;
        for (Long chatId : chatIds) {
          Settings.instance().setInAggregator(tdlib.id(), aggId, chatId, checked[i]);
        }
      }
      UI.showToast(R.string.AddedToAggregator, Toast.LENGTH_SHORT);
      if (onDone != null) {
        onDone.run();
      }
    });
    builder.setNeutralButton(R.string.CreateAggregator, (dialog, which) ->
      showCreateAggregatorDialog(context.context(), tdlib, created -> {
        for (Long chatId : chatIds) {
          Settings.instance().setInAggregator(tdlib.id(), created.id, chatId, true);
        }
        UI.showToast(R.string.AddedToAggregator, Toast.LENGTH_SHORT);
        if (onDone != null) {
          onDone.run();
        }
      })
    );
    builder.setNegativeButton(R.string.Cancel, null);
    builder.show();
  }

  public interface AggregatorCreatedCallback {
    void onCreated (Settings.AggregatorFolder folder);
  }

  public static void showCreateAggregatorDialog (@NonNull Context ctx, @NonNull Tdlib tdlib, @Nullable AggregatorCreatedCallback callback) {
    EditText input = new EditText(ctx);
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    input.setHint(R.string.NewAggregatorName);
    int pad = Screen.dp(16f);
    FrameLayoutFix container = new FrameLayoutFix(ctx);
    container.setPadding(pad, Screen.dp(8f), pad, 0);
    container.addView(input, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    new AlertDialog.Builder(ctx, Theme.dialogTheme())
      .setTitle(R.string.CreateAggregator)
      .setView(container)
      .setPositiveButton(R.string.OK, (d, w) -> {
        String name = input.getText().toString().trim();
        if (!TextUtils.isEmpty(name)) {
          Settings.AggregatorFolder folder = Settings.instance().createAggregator(tdlib.id(), name);
          if (callback != null) {
            callback.onCreated(folder);
          }
        }
      })
      .setNegativeButton(R.string.Cancel, null)
      .show();
  }

  private static final class FeedItem {
    final long chatId;
    final long messageId;
    final int date;
    final String channelTitle;
    final String bodyText;

    FeedItem (long chatId, long messageId, int date, String channelTitle, String bodyText) {
      this.chatId = chatId;
      this.messageId = messageId;
      this.date = date;
      this.channelTitle = channelTitle;
      this.bodyText = bodyText;
    }

    String key () {
      return chatId + ":" + messageId;
    }
  }

  private RecyclerView recyclerView;
  private LinearLayoutManager layoutManager;
  private FeedAdapter adapter;
  private TextView emptyView;

  private final List<FeedItem> items = new ArrayList<>();
  private final Set<String> itemKeys = new HashSet<>();
  private final Set<String> viewedKeys = new HashSet<>();
  private final Map<Long, Long> oldestMessageByChat = new HashMap<>();
  private final Set<Long> exhaustedChats = new HashSet<>();
  private final Set<Long> subscribedChats = new HashSet<>();
  private boolean isLoadingOlder;

  public ChannelAggregatorController (@NonNull Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public int getId () {
    return R.id.btn_channelAggregator;
  }

  @Override
  public CharSequence getName () {
    Settings.AggregatorFolder folder = Settings.instance().getAggregator(tdlib.id(), getArguments());
    return folder != null ? folder.name : Lang.getString(R.string.ChannelAggregator);
  }

  @Override
  protected int getBackButton () {
    return BackHeaderButton.TYPE_BACK;
  }

  @Override
  protected View onCreateView (Context context) {
    FrameLayoutFix root = new FrameLayoutFix(context);
    root.setBackgroundColor(Theme.backgroundColor());
    addThemeBackgroundColorListener(root, ColorId.background);

    layoutManager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false);
    layoutManager.setStackFromEnd(true);

    recyclerView = new RecyclerView(context);
    recyclerView.setLayoutManager(layoutManager);
    adapter = new FeedAdapter();
    recyclerView.setAdapter(adapter);
    recyclerView.setPadding(0, Screen.dp(6f), 0, Screen.dp(6f));
    recyclerView.setClipToPadding(false);
    recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrolled (@NonNull RecyclerView rv, int dx, int dy) {
        markVisibleMessagesRead();
        if (dy < 0 && !isLoadingOlder && layoutManager.findFirstVisibleItemPosition() <= 3) {
          loadOlderMessages();
        }
      }

      @Override
      public void onScrollStateChanged (@NonNull RecyclerView rv, int newState) {
        markVisibleMessagesRead();
      }
    });
    root.addView(recyclerView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    emptyView = new TextView(context);
    emptyView.setGravity(Gravity.CENTER);
    emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    emptyView.setTypeface(Fonts.getRobotoRegular());
    emptyView.setTextColor(Theme.textDecentColor());
    addThemeTextColorListener(emptyView, ColorId.textLight);
    emptyView.setPadding(Screen.dp(32f), Screen.dp(32f), Screen.dp(32f), Screen.dp(32f));
    emptyView.setVisibility(View.GONE);
    root.addView(emptyView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    loadFeed();
    return root;
  }

  @Override
  public void onFocus () {
    super.onFocus();
    markVisibleMessagesRead();
  }

  @Override
  public void destroy () {
    super.destroy();
    for (Long chatId : subscribedChats) {
      tdlib.listeners().unsubscribeFromMessageUpdates(chatId, this);
    }
    subscribedChats.clear();
  }

  private void loadFeed () {
    LinkedHashSet<Long> chatIds = Settings.instance().getAggregatorChatIds(tdlib.id(), getArguments());
    if (chatIds.isEmpty()) {
      updateEmptyState(true);
      return;
    }

    for (Long chatId : chatIds) {
      if (subscribedChats.add(chatId)) {
        tdlib.listeners().subscribeToMessageUpdates(chatId, this);
      }
    }

    AtomicInteger remaining = new AtomicInteger(chatIds.size());
    List<FeedItem> collected = Collections.synchronizedList(new ArrayList<>());

    for (Long chatId : chatIds) {
      tdlib.client().send(new TdApi.GetChatHistory(chatId, 0, 0, INITIAL_PER_CHANNEL_LIMIT, false), object -> {
        if (object.getConstructor() == TdApi.Messages.CONSTRUCTOR) {
          TdApi.Message[] messages = ((TdApi.Messages) object).messages;
          if (messages == null || messages.length == 0) {
            exhaustedChats.add(chatId);
          } else {
            long minId = Long.MAX_VALUE;
            String title = tdlib.chatTitle(chatId);
            for (TdApi.Message msg : messages) {
              if (msg.id < minId) {
                minId = msg.id;
              }
              FeedItem item = toFeedItem(msg, title);
              if (item != null) {
                collected.add(item);
              }
            }
            oldestMessageByChat.put(chatId, minId);
          }
        } else {
          exhaustedChats.add(chatId);
        }

        if (remaining.decrementAndGet() == 0) {
          tdlib.ui().post(() -> {
            if (isDestroyed()) {
              return;
            }
            mergeItems(collected, true);
          });
        }
      });
    }
  }

  private void loadOlderMessages () {
    LinkedHashSet<Long> chatIds = Settings.instance().getAggregatorChatIds(tdlib.id(), getArguments());
    List<Long> toLoad = new ArrayList<>();
    for (Long chatId : chatIds) {
      if (!exhaustedChats.contains(chatId) && oldestMessageByChat.containsKey(chatId)) {
        toLoad.add(chatId);
      }
    }
    if (toLoad.isEmpty()) {
      return;
    }
    isLoadingOlder = true;
    AtomicInteger remaining = new AtomicInteger(toLoad.size());
    List<FeedItem> collected = Collections.synchronizedList(new ArrayList<>());

    for (Long chatId : toLoad) {
      long fromId = oldestMessageByChat.get(chatId);
      tdlib.client().send(new TdApi.GetChatHistory(chatId, fromId, 0, OLDER_PER_CHANNEL_LIMIT, false), object -> {
        if (object.getConstructor() == TdApi.Messages.CONSTRUCTOR) {
          TdApi.Message[] messages = ((TdApi.Messages) object).messages;
          if (messages == null || messages.length == 0) {
            exhaustedChats.add(chatId);
          } else {
            long minId = fromId;
            String title = tdlib.chatTitle(chatId);
            for (TdApi.Message msg : messages) {
              if (msg.id < minId) {
                minId = msg.id;
              }
              FeedItem item = toFeedItem(msg, title);
              if (item != null) {
                collected.add(item);
              }
            }
            if (minId == fromId) {
              exhaustedChats.add(chatId);
            } else {
              oldestMessageByChat.put(chatId, minId);
            }
          }
        } else {
          exhaustedChats.add(chatId);
        }

        if (remaining.decrementAndGet() == 0) {
          tdlib.ui().post(() -> {
            isLoadingOlder = false;
            if (isDestroyed()) {
              return;
            }
            if (!collected.isEmpty()) {
              mergeItems(collected, false);
            }
          });
        }
      });
    }
  }

  private void mergeItems (List<FeedItem> newItems, boolean scrollToBottom) {
    int added = 0;
    for (FeedItem item : newItems) {
      if (itemKeys.add(item.key())) {
        items.add(item);
        added++;
      }
    }
    if (added > 0) {
      Collections.sort(items, (a, b) -> {
        int cmp = Integer.compare(a.date, b.date);
        return cmp != 0 ? cmp : Long.compare(a.messageId, b.messageId);
      });
      adapter.notifyDataSetChanged();
      if (scrollToBottom && !items.isEmpty()) {
        recyclerView.scrollToPosition(items.size() - 1);
      }
      recyclerView.post(this::markVisibleMessagesRead);
    }
    updateEmptyState(false);
  }

  private void updateEmptyState (boolean noChannels) {
    if (emptyView == null || recyclerView == null) {
      return;
    }
    if (noChannels) {
      emptyView.setText(Lang.getString(R.string.AggregatorEmpty) + "\n\n" + Lang.getString(R.string.AggregatorEmptyHint));
      emptyView.setVisibility(View.VISIBLE);
      recyclerView.setVisibility(View.GONE);
    } else if (items.isEmpty()) {
      emptyView.setText(Lang.getString(R.string.AggregatorNoMessages));
      emptyView.setVisibility(View.VISIBLE);
      recyclerView.setVisibility(View.GONE);
    } else {
      emptyView.setVisibility(View.GONE);
      recyclerView.setVisibility(View.VISIBLE);
    }
  }

  private void markVisibleMessagesRead () {
    if (isDestroyed() || !isFocused() || layoutManager == null || items.isEmpty()) {
      return;
    }
    int first = layoutManager.findFirstVisibleItemPosition();
    int last = layoutManager.findLastVisibleItemPosition();
    if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) {
      return;
    }
    first = Math.max(0, first);
    last = Math.min(items.size() - 1, last);
    for (int i = first; i <= last; i++) {
      FeedItem item = items.get(i);
      if (viewedKeys.add(item.key())) {
        tdlib.client().send(
          new TdApi.ViewMessages(item.chatId, new long[] { item.messageId }, new TdApi.MessageSourceChatHistory(), true),
          tdlib.silentHandler()
        );
      }
    }
  }

  private FeedItem toFeedItem (TdApi.Message msg, String channelTitle) {
    if (msg == null || msg.content == null) {
      return null;
    }
    String body = describeContent(msg.content);
    if (TextUtils.isEmpty(body)) {
      return null;
    }
    return new FeedItem(msg.chatId, msg.id, msg.date, channelTitle, body);
  }

  private String describeContent (TdApi.MessageContent content) {
    TdApi.FormattedText textObj = Td.textOrCaption(content);
    String text = textObj != null ? textObj.text : null;
    String prefix = null;
    switch (content.getConstructor()) {
      case TdApi.MessagePhoto.CONSTRUCTOR:
        prefix = "[Photo]";
        break;
      case TdApi.MessageVideo.CONSTRUCTOR:
        prefix = "[Video]";
        break;
      case TdApi.MessageAnimation.CONSTRUCTOR:
        prefix = "[GIF]";
        break;
      case TdApi.MessageDocument.CONSTRUCTOR:
        TdApi.MessageDocument doc = (TdApi.MessageDocument) content;
        prefix = doc.document != null && !TextUtils.isEmpty(doc.document.fileName)
          ? "[File: " + doc.document.fileName + "]"
          : "[Document]";
        break;
      case TdApi.MessageAudio.CONSTRUCTOR:
        prefix = "[Audio]";
        break;
      case TdApi.MessageVoiceNote.CONSTRUCTOR:
        prefix = "[Voice]";
        break;
      case TdApi.MessageVideoNote.CONSTRUCTOR:
        prefix = "[Video message]";
        break;
      case TdApi.MessageSticker.CONSTRUCTOR:
        TdApi.MessageSticker st = (TdApi.MessageSticker) content;
        prefix = st.sticker != null && !TextUtils.isEmpty(st.sticker.emoji) ? st.sticker.emoji + " [Sticker]" : "[Sticker]";
        break;
      case TdApi.MessagePoll.CONSTRUCTOR:
        TdApi.MessagePoll poll = (TdApi.MessagePoll) content;
        prefix = poll.poll != null && poll.poll.question != null ? "[Poll] " + poll.poll.question.text : "[Poll]";
        break;
    }
    if (!TextUtils.isEmpty(prefix) && !TextUtils.isEmpty(text)) {
      return prefix + "\n" + text;
    }
    return !TextUtils.isEmpty(text) ? text : prefix;
  }

  @Override
  public void onNewMessage (TdApi.Message message) {
    if (message == null || !subscribedChats.contains(message.chatId)) {
      return;
    }
    FeedItem item = toFeedItem(message, tdlib.chatTitle(message.chatId));
    if (item == null) {
      return;
    }
    tdlib.ui().post(() -> {
      if (isDestroyed()) {
        return;
      }
      boolean atBottom = layoutManager != null && layoutManager.findLastVisibleItemPosition() >= items.size() - 2;
      mergeItems(Collections.singletonList(item), atBottom);
    });
  }

  @Override
  public void onMessagesDeleted (long chatId, long[] messageIds) {
    if (messageIds == null || messageIds.length == 0 || !subscribedChats.contains(chatId)) {
      return;
    }
    tdlib.ui().post(() -> {
      if (isDestroyed()) {
        return;
      }
      boolean changed = false;
      for (long id : messageIds) {
        String key = chatId + ":" + id;
        if (itemKeys.remove(key)) {
          for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).chatId == chatId && items.get(i).messageId == id) {
              items.remove(i);
              changed = true;
              break;
            }
          }
        }
      }
      if (changed) {
        adapter.notifyDataSetChanged();
        updateEmptyState(false);
      }
    });
  }

  private class FeedAdapter extends RecyclerView.Adapter<FeedHolder> {
    @NonNull
    @Override
    public FeedHolder onCreateViewHolder (@NonNull ViewGroup parent, int viewType) {
      LinearLayout card = new LinearLayout(parent.getContext());
      card.setOrientation(LinearLayout.VERTICAL);
      int padH = Screen.dp(14f);
      int padV = Screen.dp(10f);
      card.setPadding(padH, padV, padH, padV);

      GradientDrawable bg = new GradientDrawable();
      bg.setColor(Theme.fillingColor());
      bg.setCornerRadius(Screen.dp(12f));
      card.setBackground(bg);

      RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      );
      lp.setMargins(Screen.dp(10f), Screen.dp(4f), Screen.dp(10f), Screen.dp(4f));
      card.setLayoutParams(lp);

      LinearLayout header = new LinearLayout(parent.getContext());
      header.setOrientation(LinearLayout.HORIZONTAL);
      header.setGravity(Gravity.CENTER_VERTICAL);

      TextView channelView = new TextView(parent.getContext());
      channelView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
      channelView.setTypeface(Fonts.getRobotoMedium());
      channelView.setTextColor(Theme.textAccentColor());
      channelView.setSingleLine(true);
      channelView.setEllipsize(TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      header.addView(channelView, titleLp);

      TextView dateView = new TextView(parent.getContext());
      dateView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
      dateView.setTypeface(Fonts.getRobotoRegular());
      dateView.setTextColor(Theme.textDecentColor());
      dateView.setPadding(Screen.dp(8f), 0, 0, 0);
      header.addView(dateView);

      card.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

      TextView bodyView = new TextView(parent.getContext());
      bodyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
      bodyView.setTypeface(Fonts.getRobotoRegular());
      bodyView.setTextColor(Theme.getColor(ColorId.text));
      bodyView.setLinkTextColor(Theme.textLinkColor());
      bodyView.setAutoLinkMask(Linkify.WEB_URLS);
      bodyView.setPadding(0, Screen.dp(6f), 0, 0);
      card.addView(bodyView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

      return new FeedHolder(card, channelView, dateView, bodyView);
    }

    @Override
    public void onBindViewHolder (@NonNull FeedHolder holder, int position) {
      FeedItem item = items.get(position);
      holder.channelView.setText(item.channelTitle);
      holder.dateView.setText(Lang.getTimestamp(item.date, TimeUnit.SECONDS));
      holder.bodyView.setText(item.bodyText);
      holder.itemView.setOnClickListener(v ->
        tdlib.ui().openChat(ChannelAggregatorController.this, item.chatId,
          new TdlibUi.ChatOpenParameters().highlightMessage(new MessageId(item.chatId, item.messageId)))
      );
    }

    @Override
    public int getItemCount () {
      return items.size();
    }
  }

  private static class FeedHolder extends RecyclerView.ViewHolder {
    final TextView channelView;
    final TextView dateView;
    final TextView bodyView;

    FeedHolder (View itemView, TextView channelView, TextView dateView, TextView bodyView) {
      super(itemView);
      this.channelView = channelView;
      this.dateView = dateView;
      this.bodyView = bodyView;
    }
  }
}
