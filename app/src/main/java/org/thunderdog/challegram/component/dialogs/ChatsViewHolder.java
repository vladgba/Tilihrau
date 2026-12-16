/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * File created on 26/04/2015 at 14:53
 */
package org.thunderdog.challegram.component.dialogs;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.annotation.Px;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.chat.MessagesManager;
import org.thunderdog.challegram.component.dialogs.ChatsAdapter.ViewType;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TGChat;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.ui.ChannelAggregatorController;
import org.thunderdog.challegram.ui.ChatsController;
import org.thunderdog.challegram.ui.ListItem;
import org.thunderdog.challegram.ui.MessagesController;
import org.thunderdog.challegram.ui.SettingHolder;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.widget.BaseView;
import org.thunderdog.challegram.widget.ListInfoView;
import org.thunderdog.challegram.widget.NoScrollTextView;
import org.thunderdog.challegram.widget.SuggestedChatsView;

public class ChatsViewHolder extends RecyclerView.ViewHolder {
  public ChatsViewHolder (View itemView) {
    super(itemView);
  }

  public static @Px int measureHeightForType (@ViewType int viewType) {
    switch (viewType) {
      case ChatsAdapter.VIEW_TYPE_CHAT:
        return ChatView.getViewHeight(Settings.instance().getChatListMode());
      case ChatsAdapter.VIEW_TYPE_INFO:
        return SettingHolder.measureHeightForType(ListItem.TYPE_LIST_INFO_VIEW);
      case ChatsAdapter.VIEW_TYPE_SUGGESTED_CHATS:
        return Screen.dp(SuggestedChatsView.DEFAULT_HEIGHT_DP);
      case ChatsAdapter.VIEW_TYPE_AGGREGATOR:
        return Screen.dp(68f);
      default:
        throw new IllegalArgumentException("viewType = " + viewType);
    }
  }

  public void setChat (TGChat chat, boolean needBackground, boolean noSeparator, boolean isSelected) {
    ((ChatView) itemView).setChat(chat);
    ((ChatView) itemView).setNeedBackground(needBackground);
    ((ChatView) itemView).setIsSelected(isSelected, false);
  }

  public void setInfo (CharSequence info) {
    if (info == null) {
      ((ListInfoView) itemView).showProgress();
    } else {
      ((ListInfoView) itemView).showInfo(info);
    }
  }

  public void setEmpty (int empty) {
    ((ListInfoView) itemView).showEmpty(Lang.getString(empty));
  }

  public void setChatIds (long[] chatIds) {
    boolean hasContent = Boolean.TRUE.equals(itemView.getTag(R.id.state));
    boolean animated = ViewCompat.isAttachedToWindow(itemView) && hasContent;
    itemView.setTag(R.id.state, chatIds.length > 0);
    ((SuggestedChatsView) itemView).setChatIds(chatIds, animated);
  }

  public void setAggregator (final ChatsController parent, final Tdlib tdlib, final Settings.AggregatorFolder folder, final Runnable onRefresh) {
    TextView titleView = itemView.findViewById(android.R.id.title);
    TextView subView = itemView.findViewById(android.R.id.text1);
    TextView badgeView = itemView.findViewById(android.R.id.text2);
    titleView.setText(folder.name);
    subView.setText(Lang.getString(R.string.AggregatorChannelsCount, String.valueOf(folder.chatIds.size())));
    int unread = 0;
    for (Long chId : folder.chatIds) {
      org.drinkless.tdlib.TdApi.Chat ch = tdlib.chat(chId);
      if (ch != null && ch.unreadCount > 0) {
        unread += ch.unreadCount;
      }
    }
    if (unread > 0) {
      badgeView.setVisibility(View.VISIBLE);
      badgeView.setText(String.valueOf(unread));
    } else {
      badgeView.setVisibility(View.GONE);
    }
    itemView.setOnClickListener(v -> {
      if (folder.chatIds.isEmpty()) {
        new android.app.AlertDialog.Builder(parent.context(), Theme.dialogTheme())
          .setTitle(folder.name)
          .setMessage(R.string.AggregatorEmptyHint)
          .setPositiveButton(R.string.OK, null)
          .show();
        return;
      }
      org.drinkless.tdlib.TdApi.Chat firstChat = null;
      for (Long chId : folder.chatIds) {
        firstChat = tdlib.chat(chId);
        if (firstChat == null) {
          firstChat = tdlib.chatSync(chId);
        }
        if (firstChat != null) {
          break;
        }
      }
      if (firstChat == null) {
        UI.showToast(R.string.AggregatorEmptyHint, Toast.LENGTH_SHORT);
        return;
      }
      MessagesController c = new MessagesController(parent.context(), tdlib);
      c.setArguments(new MessagesController.Arguments(null, firstChat, null, null, null, MessagesManager.HIGHLIGHT_MODE_NONE, null).setAggregatorId(folder.id));
      parent.context().navigation().navigateTo(c);
    });
    itemView.setOnLongClickListener(v -> {
      CharSequence[] options = new CharSequence[] {
        Lang.getString(R.string.CreateAggregator),
        Lang.getString(R.string.RenameAggregator),
        Lang.getString(R.string.DeleteAggregator)
      };
      new android.app.AlertDialog.Builder(parent.context(), Theme.dialogTheme())
        .setTitle(folder.name)
        .setItems(options, (dialog, which) -> {
          if (which == 0) {
            ChannelAggregatorController.showCreateAggregatorDialog(parent.context(), tdlib, created -> onRefresh.run());
          } else if (which == 1) {
            android.widget.EditText input = new android.widget.EditText(parent.context());
            input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setText(folder.name);
            input.setSelection(folder.name.length());
            me.vkryl.android.widget.FrameLayoutFix container = new me.vkryl.android.widget.FrameLayoutFix(parent.context());
            container.setPadding(Screen.dp(16f), Screen.dp(8f), Screen.dp(16f), 0);
            container.addView(input, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            new android.app.AlertDialog.Builder(parent.context(), Theme.dialogTheme())
              .setTitle(R.string.RenameAggregator)
              .setView(container)
              .setPositiveButton(R.string.OK, (d, w) -> {
                String name = input.getText().toString().trim();
                if (!TextUtils.isEmpty(name)) {
                  Settings.instance().renameAggregator(tdlib.id(), folder.id, name);
                  onRefresh.run();
                }
              })
              .setNegativeButton(R.string.Cancel, null)
              .show();
          } else if (which == 2) {
            Settings.instance().deleteAggregator(tdlib.id(), folder.id);
            onRefresh.run();
          }
        })
        .show();
      return true;
    });
  }

  public static ChatsViewHolder create (Context context, Tdlib tdlib, @ViewType int viewType, @Nullable ChatsController parentController, @Nullable ViewController<?> themeProvider, BaseView.ActionListProvider actionListProvider) {
    switch (viewType) {
      case ChatsAdapter.VIEW_TYPE_CHAT: {
        ChatView view = new ChatView(context, tdlib);
        view.setPreviewActionListProvider(actionListProvider);
        view.setLongPressInterceptor(parentController);
        if (parentController != null) {
          view.setAnimationsDisabled(parentController.isLaunching());
          view.setOnClickListener(parentController);
          view.setOnLongClickListener(parentController);
        } else {
          view.setEnabled(false);
          view.setOnClickListener(null);
          view.setOnLongClickListener(null);
        }
        if (themeProvider != null) {
          themeProvider.addThemeInvalidateListener(view);
        }
        return new ChatsViewHolder(view);
      }
      case ChatsAdapter.VIEW_TYPE_INFO: {
        ListInfoView view = new ListInfoView(context);
        if (themeProvider != null) {
          view.addThemeListeners(themeProvider);
        }
        return new ChatsViewHolder(view);
      }
      case ChatsAdapter.VIEW_TYPE_EMPTY: {
        TextView textView = new NoScrollTextView(context);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
        textView.setTypeface(Fonts.getRobotoRegular());
        textView.setPadding(Screen.dp(16f), Screen.dp(16f), Screen.dp(16f), Screen.dp(16f));
        textView.setGravity(Gravity.CENTER);
        textView.setTextColor(Theme.textDecentColor());
        if (themeProvider != null) {
          themeProvider.addThemeTextColorListener(textView, ColorId.textLight);
        }
        textView.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return new ChatsViewHolder(textView);
      }
      case ChatsAdapter.VIEW_TYPE_SUGGESTED_CHATS: {
        SuggestedChatsView view = new SuggestedChatsView(context, tdlib);
        view.setId(R.id.btn_chatsSuggestion);
        view.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        view.setOnClickListener(parentController);
        if (themeProvider != null) {
          themeProvider.addThemeInvalidateListener(view);
        }
        return new ChatsViewHolder(view);
      }
      case ChatsAdapter.VIEW_TYPE_AGGREGATOR: {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Screen.dp(13f), Screen.dp(8f), Screen.dp(14f), Screen.dp(8f));
        row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(68f)));
        row.setClickable(true);
        row.setFocusable(true);
        RippleSupport.setTransparentSelector(row);

        ImageView iconView = new ImageView(context);
        iconView.setId(android.R.id.icon);
        iconView.setScaleType(ImageView.ScaleType.CENTER);
        iconView.setImageResource(R.drawable.baseline_bullhorn_24);
        iconView.setColorFilter(Theme.getColor(ColorId.fillingPositiveContent));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Theme.getColor(ColorId.fillingPositive));
        iconView.setBackground(circle);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(Screen.dp(50f), Screen.dp(50f));
        iconLp.rightMargin = Screen.dp(13f);
        row.addView(iconView, iconLp);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setId(android.R.id.title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
        titleView.setTypeface(Fonts.getRobotoMedium());
        titleView.setTextColor(Theme.getColor(ColorId.text));
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView);

        TextView subView = new TextView(context);
        subView.setId(android.R.id.text1);
        subView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        subView.setTypeface(Fonts.getRobotoRegular());
        subView.setTextColor(Theme.textDecentColor());
        subView.setSingleLine(true);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(subView);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badgeView = new TextView(context);
        badgeView.setId(android.R.id.text2);
        badgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        badgeView.setTypeface(Fonts.getRobotoMedium());
        badgeView.setTextColor(Theme.getColor(ColorId.badgeText));
        badgeView.setGravity(Gravity.CENTER);
        badgeView.setPadding(Screen.dp(7f), Screen.dp(2f), Screen.dp(7f), Screen.dp(2f));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Theme.getColor(ColorId.badge));
        badgeBg.setCornerRadius(Screen.dp(12f));
        badgeView.setBackground(badgeBg);
        badgeView.setMinWidth(Screen.dp(22f));
        row.addView(badgeView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Screen.dp(22f)));

        return new ChatsViewHolder(row);
      }
      default: {
        throw new IllegalArgumentException("viewType == " + viewType);
      }
    }
  }
}
